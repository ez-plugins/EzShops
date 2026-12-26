package com.skyblockexp.ezshops.sellwand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.skyblockexp.ezshops.AbstractEzShopsTest;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class SellWandCommandTest extends AbstractEzShopsTest {

    @TempDir
    Path dir;

    private final AtomicInteger reloads = new AtomicInteger();
    private SellWandService service;
    private SellWandCommand command;
    private PlayerMock admin;
    private PlayerMock target;

    @BeforeEach
    void setUp() {
        service = SellWandTestSupport.service(dir, SellWandAlerts.NONE, true);
        command = new SellWandCommand(org.mockito.Mockito.mock(org.bukkit.plugin.Plugin.class), service, () -> {
            reloads.incrementAndGet();
            return 7;
        });
        admin = server.addPlayer("admin");
        admin.setOp(true);
        target = server.addPlayer("target");
    }

    private void run(PlayerMock sender, String... args) {
        assertTrue(command.onCommand(sender, null, "sellwand", args));
    }

    private int wandCount(PlayerMock player) {
        int count = 0;
        for (ItemStack stack : player.getInventory().getContents()) {
            if (stack != null && service.isWandItem(stack)) {
                count += stack.getAmount();
            }
        }
        return count;
    }

    private String all(PlayerMock player) {
        final StringBuilder out = new StringBuilder();
        String message;
        while ((message = player.nextMessage()) != null) {
            out.append(message).append('\n');
        }
        return out.toString();
    }

    @Test
    void giveCreatesRegisteredDistinctWandsAndNotifiesBoth() {
        run(admin, "give", "target", "basic", "3");

        assertEquals(3, wandCount(target));
        assertTrue(all(admin).contains("Gave"));
        assertTrue(all(target).contains("received"));
        final var tags = new java.util.HashSet<java.util.UUID>();
        final SellWandItems items = new SellWandItems("ezshops");
        for (ItemStack stack : target.getInventory().getContents()) {
            if (stack != null && service.isWandItem(stack)) {
                tags.add(items.read(stack).orElseThrow().wandId());
            }
        }
        assertEquals(3, tags.size());
    }

    @Test
    void giveWithUsesOverrideSetsThatManyUses() {
        run(admin, "give", "target", "basic", "1", "5");
        for (ItemStack stack : target.getInventory().getContents()) {
            if (stack != null && service.isWandItem(stack)) {
                assertEquals(5, new SellWandItems("ezshops").read(stack).orElseThrow().usesMirror());
            }
        }
    }

    @Test
    void giveAmountIsCappedToProtectAgainstHugeLoops() {
        run(admin, "give", "target", "forever", "100000");
        int total = 0;
        for (ItemStack stack : target.getInventory().getContents()) {
            if (stack != null && service.isWandItem(stack)) {
                total += stack.getAmount();
            }
        }
        // Whatever did not fit in the inventory was dropped; nothing beyond the cap was created.
        assertTrue(total <= SellWandCommand.MAX_GIVE_AMOUNT);
    }

    @Test
    void rejectsBadInput() {
        run(admin, "give", "ghost", "basic");
        assertTrue(all(admin).contains("not found"));
        run(admin, "give", "target", "nope");
        assertTrue(all(admin).contains("Unknown sell wand type"));
        run(admin, "give", "target", "basic", "abc");
        assertTrue(all(admin).contains("Invalid number"));
        run(admin, "give", "target", "basic", "-2");
        assertTrue(all(admin).contains("Invalid number"));
        run(admin, "give", "target");
        assertTrue(all(admin).contains("Usage"));
        assertEquals(0, wandCount(target));
    }

    @Test
    void requiresAdminPermission() {
        run(target, "give", "target", "basic");
        assertTrue(all(target).contains("permission"));
        assertEquals(0, wandCount(target));
        assertEquals(0, reloads.get());
        run(target, "reload");
        assertEquals(0, reloads.get());
    }

    @Test
    void listShowsEveryConfiguredType() {
        run(admin, "list");
        final String output = all(admin);
        assertTrue(output.contains("basic"));
        assertTrue(output.contains("forever"));
        assertTrue(output.contains("Unlimited"));
    }

    @Test
    void reloadDelegatesAndReportsCount() {
        run(admin, "reload");
        assertEquals(1, reloads.get());
        assertTrue(all(admin).contains("7"));
    }

    @Test
    void unknownSubcommandShowsUsage() {
        run(admin, "wat");
        assertTrue(all(admin).contains("Usage"));
        run(admin);
        assertTrue(all(admin).contains("Usage"));
    }

    @Test
    void tabCompletesSubcommandsPlayersAndTypes() {
        assertEquals(List.of("give"), command.onTabComplete(admin, null, "sellwand", new String[] {"g"}));
        assertTrue(command.onTabComplete(admin, null, "sellwand", new String[] {"give", "ta"}).contains("target"));
        assertEquals(List.of("basic"),
                command.onTabComplete(admin, null, "sellwand", new String[] {"give", "target", "b"}));
        assertTrue(command.onTabComplete(target, null, "sellwand", new String[] {""}).isEmpty());
        assertNotNull(Material.STICK);
        assertFalse(command.onTabComplete(admin, null, "sellwand", new String[] {""}).isEmpty());
        assertNull(target.nextMessage());
    }
}

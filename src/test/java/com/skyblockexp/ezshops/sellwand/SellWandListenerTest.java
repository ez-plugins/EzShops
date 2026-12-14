package com.skyblockexp.ezshops.sellwand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.skyblockexp.ezshops.AbstractEzShopsTest;
import java.nio.file.Path;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class SellWandListenerTest extends AbstractEzShopsTest {

    @TempDir
    Path dir;

    private SellWandService service;
    private SellWandListener listener;
    private PlayerMock player;
    private Block chest;

    @BeforeEach
    void setUp() {
        service = SellWandTestSupport.service(dir, SellWandAlerts.NONE, true);
        listener = new SellWandListener(service, amount -> "$" + amount);
        player = server.addPlayer();
        player.addAttachment(org.mockbukkit.mockbukkit.MockBukkit.createMockPlugin(), SellWandListener.PERMISSION_USE, true);
        final World world = server.addSimpleWorld("wands");
        chest = world.getBlockAt(0, 64, 0);
        chest.setType(Material.CHEST);
    }

    private PlayerInteractEvent click(Block block, EquipmentSlot hand, Action action) {
        final PlayerInteractEvent event = new PlayerInteractEvent(player, action,
                player.getInventory().getItemInMainHand(), block, BlockFace.UP, hand);
        listener.onInteract(event);
        return event;
    }

    private ItemStack giveWand(int uses) {
        final ItemStack wand = service.issue(service.configuration().type("basic").orElseThrow(), uses).orElseThrow();
        player.getInventory().setItemInMainHand(wand);
        return wand;
    }

    private static int usesMirror(ItemStack item) {
        return new SellWandItems("ezshops").read(item).orElseThrow().usesMirror();
    }

    private String drainMessages() {
        final StringBuilder all = new StringBuilder();
        String message;
        while ((message = player.nextMessage()) != null) {
            all.append(message).append('\n');
        }
        return all.toString();
    }

    @Test
    void rightClickingAChestSellsReportsAndKeepsTheWand() {
        giveWand(0);
        final PlayerInteractEvent event = click(chest, EquipmentSlot.HAND, Action.RIGHT_CLICK_BLOCK);

        assertTrue(event.isCancelled(), "chest must not open");
        final String messages = drainMessages();
        assertTrue(messages.contains("Sold"), messages);
        assertTrue(messages.contains("2"), "uses left should be reported: " + messages);
        final ItemStack held = player.getInventory().getItemInMainHand();
        assertEquals(Material.BLAZE_ROD, held.getType());
        assertEquals(2, usesMirror(held));
    }

    @Test
    void lastUseRemovesTheWandFromTheHand() {
        giveWand(1);
        click(chest, EquipmentSlot.HAND, Action.RIGHT_CLICK_BLOCK);

        assertTrue(player.getInventory().getItemInMainHand().getType() == Material.AIR
                || player.getInventory().getItemInMainHand() == null);
        assertTrue(drainMessages().contains("broke"));
    }

    @Test
    void offHandAndLeftClicksAreIgnored() {
        giveWand(0);
        assertFalse(click(chest, EquipmentSlot.OFF_HAND, Action.RIGHT_CLICK_BLOCK).isCancelled());
        assertFalse(click(chest, EquipmentSlot.HAND, Action.LEFT_CLICK_BLOCK).isCancelled());
        assertNull(player.nextMessage());
    }

    @Test
    void nonContainerBlockIsCancelledButNothingIsSold() {
        giveWand(0);
        final Block stone = chest.getWorld().getBlockAt(5, 64, 5);
        stone.setType(Material.STONE);

        assertTrue(click(stone, EquipmentSlot.HAND, Action.RIGHT_CLICK_BLOCK).isCancelled());
        assertNull(player.nextMessage());
    }

    @Test
    void protectedBlockIsNotSold() {
        giveWand(0);
        final PlayerInteractEvent event = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK,
                player.getInventory().getItemInMainHand(), chest, BlockFace.UP, EquipmentSlot.HAND);
        event.setUseInteractedBlock(Event.Result.DENY);
        listener.onInteract(event);
        assertNull(player.nextMessage());
    }

    @Test
    void playerWithoutPermissionGetsMessageAndNoUseIsConsumed() {
        final PlayerMock other = server.addPlayer("other");
        player = other;
        final ItemStack wand = giveWand(0);
        final PlayerInteractEvent event = click(chest, EquipmentSlot.HAND, Action.RIGHT_CLICK_BLOCK);

        assertTrue(event.isCancelled());
        assertTrue(drainMessages().contains("permission"));
        assertEquals(3, usesMirror(wand));
    }

    @Test
    void ordinaryItemsAreUntouched() {
        player.getInventory().setItemInMainHand(new ItemStack(Material.STICK));
        assertFalse(click(chest, EquipmentSlot.HAND, Action.RIGHT_CLICK_BLOCK).isCancelled());
        assertNotNull(player.getInventory().getItemInMainHand());
    }

    @Test
    void invalidWandShowsTheInvalidMessage() {
        final ItemStack forged = new SellWandItems("ezshops")
                .create(service.configuration().type("basic").orElseThrow(), java.util.UUID.randomUUID(), 3)
                .orElseThrow();
        player.getInventory().setItemInMainHand(forged);
        click(chest, EquipmentSlot.HAND, Action.RIGHT_CLICK_BLOCK);
        assertTrue(drainMessages().contains("invalid"));
    }
}

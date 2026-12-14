package com.skyblockexp.ezshops.sellwand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.skyblockexp.ezshops.AbstractEzShopsTest;
import java.nio.file.Path;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class SellWandDupeDetectionTest extends AbstractEzShopsTest {

    @TempDir
    Path dir;

    private SellWandTestSupport.Recorder recorder;
    private SellWandService service;
    private SellWandType basic;
    private PlayerMock player;
    private Inventory container;

    @BeforeEach
    void setUp() {
        recorder = new SellWandTestSupport.Recorder();
        service = SellWandTestSupport.service(dir, recorder, true);
        basic = service.configuration().type("basic").orElseThrow();
        player = server.addPlayer();
        container = server.createInventory(null, 27);
    }

    @Test
    void legitimateRepeatedUseRaisesNoAlert() {
        final ItemStack wand = service.issue(basic, 0).orElseThrow();
        service.use(player, wand, container, 0L);
        service.use(player, wand, container, 1L);
        assertTrue(recorder.alerts.isEmpty());
    }

    @Test
    void staleCopyIsFlaggedAsDuplicateButStillSharesThePool() {
        final ItemStack original = service.issue(basic, 0).orElseThrow();
        final ItemStack copy = original.clone();
        service.use(player, original, container, 0L);
        assertTrue(recorder.alerts.isEmpty());

        final SellWandUseResult result = service.use(player, copy, container, 1L);

        assertEquals(1, recorder.alerts.size());
        final SellWandAlert alert = recorder.alerts.get(0);
        assertEquals(SellWandAlert.Reason.DUPLICATE_COPY, alert.reason());
        assertEquals(player.getUniqueId(), alert.playerId());
        assertEquals(player.getName(), alert.playerName());
        assertEquals("basic", alert.typeId());
        // The shared pool went 3 -> 2 -> 1, so the copy cannot create extra uses.
        assertEquals(1, result.usesLeft());
    }

    @Test
    void copyIsSyncedAfterUseSoItIsNotFlaggedTwice() {
        final ItemStack original = service.issue(basic, 0).orElseThrow();
        final ItemStack copy = original.clone();
        service.use(player, original, container, 0L);
        service.use(player, copy, container, 1L);
        recorder.alerts.clear();
        service.use(player, copy, container, 2L);
        assertTrue(recorder.alerts.isEmpty());
    }

    @Test
    void usedUpWandCopyIsReportedAsUnregistered() {
        final ItemStack wand = service.issue(basic, 1).orElseThrow();
        final ItemStack copy = wand.clone();
        assertTrue(service.use(player, wand, container, 0L).wandBroke());

        assertEquals(SellWandUseResult.Status.INVALID_WAND, service.use(player, copy, container, 1L).status());

        assertEquals(1, recorder.alerts.size());
        assertEquals(SellWandAlert.Reason.UNREGISTERED_WAND, recorder.alerts.get(0).reason());
    }

    @Test
    void forgedWandIsReportedWithItsIds() {
        final UUID forgedId = UUID.randomUUID();
        final ItemStack forged = new SellWandItems("ezshops").create(basic, forgedId, 3).orElseThrow();

        service.use(player, forged, container, 0L);

        assertEquals(1, recorder.alerts.size());
        assertEquals(forgedId, recorder.alerts.get(0).wandId());
        assertEquals("basic", recorder.alerts.get(0).typeId());
    }

    @Test
    void malformedTagIsReported() {
        final ItemStack item = new ItemStack(Material.STICK);
        final var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(new org.bukkit.NamespacedKey("ezshops", "sellwand_id"),
                org.bukkit.persistence.PersistentDataType.STRING, "not-a-uuid");
        item.setItemMeta(meta);

        assertEquals(SellWandUseResult.Status.INVALID_WAND, service.use(player, item, container, 0L).status());

        assertEquals(1, recorder.alerts.size());
        assertEquals(SellWandAlert.Reason.MALFORMED_TAG, recorder.alerts.get(0).reason());
        assertNull(recorder.alerts.get(0).wandId());
    }

    @Test
    void plainItemsAndUnlimitedWandsNeverAlert() {
        service.use(player, new ItemStack(Material.STICK), container, 0L);
        final SellWandType forever = service.configuration().type("forever").orElseThrow();
        final ItemStack wand = service.issue(forever, 0).orElseThrow();
        final ItemStack copy = wand.clone();
        service.use(player, wand, container, 0L);
        service.use(player, copy, container, 1L);
        assertTrue(recorder.alerts.isEmpty());
    }
}

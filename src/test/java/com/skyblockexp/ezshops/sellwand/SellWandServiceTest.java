package com.skyblockexp.ezshops.sellwand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.skyblockexp.ezshops.AbstractEzShopsTest;
import com.skyblockexp.ezshops.shop.ContainerSaleResult;
import java.io.File;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.Material;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class SellWandServiceTest extends AbstractEzShopsTest {

    @TempDir
    Path dir;

    private final AtomicBoolean saleSucceeds = new AtomicBoolean(true);
    private SellWandService service;
    private SellWandItems items;
    private SellWandType basic;
    private PlayerMock player;
    private Inventory container;

    @BeforeEach
    void setUp() throws Exception {
        final YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                sellwands:
                  basic:
                    material: BLAZE_ROD
                    max-uses: 2
                    multiplier: 2.0
                    cooldown-seconds: 10
                  forever:
                    material: STICK
                    max-uses: -1
                    cooldown-seconds: 0
                """);
        final SellWandConfiguration config = SellWandConfiguration.from(yaml, Logger.getAnonymousLogger());
        items = new SellWandItems("ezshops");
        final SellWandUsageStore store = new SellWandUsageStore(new File(dir.toFile(), "usage.yml"),
                Logger.getAnonymousLogger());
        service = new SellWandService(items, store, (p, inv, mult) -> saleSucceeds.get()
                ? ContainerSaleResult.sold(10.0D * mult, 3, "3x Stone")
                : ContainerSaleResult.failure(ContainerSaleResult.Status.NOTHING_SELLABLE, "nothing"), config);
        basic = config.type("basic").orElseThrow();
        player = server.addPlayer();
        container = server.createInventory(null, 27);
    }

    @Test
    void issuedWandIsTaggedAndEachWandHasUniqueId() {
        final ItemStack a = service.issue(basic, 0).orElseThrow();
        final ItemStack b = service.issue(basic, 0).orElseThrow();
        assertTrue(service.isWandItem(a));
        assertEquals("basic", items.read(a).orElseThrow().typeId());
        assertNotEquals(items.read(a).orElseThrow().wandId(), items.read(b).orElseThrow().wandId());
    }

    @Test
    void wandBreaksAfterConfiguredUses() {
        final ItemStack wand = service.issue(basic, 0).orElseThrow();
        final SellWandUseResult first = service.use(player, wand, container, 0L);
        assertEquals(SellWandUseResult.Status.SOLD, first.status());
        assertEquals(1, first.usesLeft());
        assertFalse(first.wandBroke());
        assertEquals(20.0D, first.sale().total());

        final SellWandUseResult second = service.use(player, wand, container, 20_000L);
        assertEquals(SellWandUseResult.Status.SOLD, second.status());
        assertTrue(second.wandBroke());

        final SellWandUseResult third = service.use(player, wand, container, 40_000L);
        assertEquals(SellWandUseResult.Status.INVALID_WAND, third.status());
    }

    @Test
    void duplicatedWandSharesTheSamePoolOfUses() {
        final ItemStack wand = service.issue(basic, 0).orElseThrow();
        final ItemStack copy = wand.clone();
        assertEquals(SellWandUseResult.Status.SOLD, service.use(player, wand, container, 0L).status());
        assertTrue(service.use(player, copy, container, 20_000L).wandBroke());
        assertEquals(SellWandUseResult.Status.INVALID_WAND, service.use(player, wand, container, 40_000L).status());
    }

    @Test
    void forgedWandWithUnregisteredIdIsRejected() {
        final ItemStack forged = items.create(basic, java.util.UUID.randomUUID(), 2).orElseThrow();
        assertEquals(SellWandUseResult.Status.INVALID_WAND, service.use(player, forged, container, 0L).status());
    }

    @Test
    void failedSaleDoesNotConsumeAUse() {
        final ItemStack wand = service.issue(basic, 1).orElseThrow();
        saleSucceeds.set(false);
        assertEquals(SellWandUseResult.Status.SALE_FAILED, service.use(player, wand, container, 0L).status());
        saleSucceeds.set(true);
        assertTrue(service.use(player, wand, container, 1L).wandBroke());
    }

    @Test
    void cooldownBlocksRapidReuseWithoutConsumingUses() {
        final ItemStack wand = service.issue(basic, 0).orElseThrow();
        service.use(player, wand, container, 1_000L);
        final SellWandUseResult blocked = service.use(player, wand, container, 2_000L);
        assertEquals(SellWandUseResult.Status.COOLDOWN, blocked.status());
        assertEquals(9_000L, blocked.cooldownRemainingMs());
        assertEquals(SellWandUseResult.Status.SOLD, service.use(player, wand, container, 11_000L).status());
    }

    @Test
    void usesOverrideAndUnlimitedTypes() {
        final SellWandType forever = service.configuration().type("forever").orElseThrow();
        final ItemStack wand = service.issue(forever, 0).orElseThrow();
        for (int i = 0; i < 5; i++) {
            final SellWandUseResult result = service.use(player, wand, container, i);
            assertEquals(SellWandType.UNLIMITED, result.usesLeft());
            assertFalse(result.wandBroke());
        }
        final ItemStack limited = service.issue(forever, 1).orElseThrow();
        assertTrue(service.use(player, limited, container, 0L).wandBroke());
    }

    @Test
    void plainItemIsNotAWand() {
        final ItemStack stick = new ItemStack(Material.STICK);
        assertFalse(service.isWandItem(stick));
        assertEquals(SellWandUseResult.Status.NOT_A_WAND, service.use(player, stick, container, 0L).status());
    }

    @Test
    void removedTypeInvalidatesWand() throws Exception {
        final ItemStack wand = service.issue(basic, 0).orElseThrow();
        service.setConfiguration(SellWandConfiguration.from(new YamlConfiguration(), Logger.getAnonymousLogger()));
        assertEquals(SellWandUseResult.Status.UNKNOWN_TYPE, service.use(player, wand, container, 0L).status());
    }
}

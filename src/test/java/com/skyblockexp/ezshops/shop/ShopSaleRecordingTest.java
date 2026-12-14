package com.skyblockexp.ezshops.shop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.skyblockexp.ezshops.AbstractEzShopsTest;
import com.skyblockexp.ezshops.config.ShopMessageConfiguration;
import com.skyblockexp.ezshops.repository.transaction.TransactionRecord;
import com.skyblockexp.ezshops.repository.transaction.TransactionRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** Regression tests for #89: every sell path must record a transaction. */
public class ShopSaleRecordingTest extends AbstractEzShopsTest {

    private final List<TransactionRecord> records = new ArrayList<>();
    private ShopTransactionService service;
    private Player player;

    @BeforeEach
    void setUp() {
        loadProviderPlugin(Mockito.mock(Economy.class));
        var plugin = loadPlugin(com.skyblockexp.ezshops.EzShopsPlugin.class);
        final TransactionRepository repository = records::add;
        server.getPluginManager().registerEvents(new ShopTransactionPersistenceListener(repository), plugin);

        ShopPricingManager pm = Mockito.mock(ShopPricingManager.class);
        when(pm.getPrice(eq(Material.BONE))).thenReturn(Optional.of(new ShopPrice(4.0, 2.0)));
        when(pm.getPrice(eq(Material.DIAMOND))).thenReturn(Optional.of(new ShopPrice(10.0, 5.0)));
        when(pm.estimateBulkTotal(eq(Material.BONE), eq(64), any())).thenReturn(128.0);
        when(pm.estimateBulkTotal(eq(Material.DIAMOND), eq(4), any())).thenReturn(20.0);

        Economy econ = Mockito.mock(Economy.class);
        when(econ.depositPlayer((org.bukkit.OfflinePlayer) any(), anyDouble()))
                .thenReturn(new EconomyResponse(0.0, 1000.0, EconomyResponse.ResponseType.SUCCESS, "ok"));
        when(econ.format(anyDouble())).thenReturn("$0.00");
        service = new ShopTransactionService(pm, econ, ShopMessageConfiguration.load(plugin).transactions());

        player = server.addPlayer("seller");
        player.addAttachment(plugin, ShopTransactionService.PERMISSION_SELL, true);
    }

    @Test
    void sellInventory_recordsOneSalePerMaterialWithRealQuantity() {
        player.getInventory().addItem(new ItemStack(Material.BONE, 64));
        player.getInventory().addItem(new ItemStack(Material.DIAMOND, 4));

        assertTrue(service.sellInventory(player).success());

        assertEquals(2, records.size());
        double total = 0;
        for (TransactionRecord record : records) {
            assertEquals(TransactionRecord.Type.SALE, record.getType());
            assertEquals(player.getUniqueId(), record.getPlayer());
            total += record.getTotal();
            Material expected = record.getQuantity() == 64 ? Material.BONE : Material.DIAMOND;
            assertEquals(expected, loadItem(record).getType());
        }
        assertEquals(148.0, total, 0.0001);
    }

    @Test
    void sellDirect_recordsSaleAndStoresItemWithAmountOne() {
        assertTrue(service.sellDirect(player, Material.BONE, 64).success());

        assertEquals(1, records.size());
        TransactionRecord record = records.get(0);
        assertEquals(64, record.getQuantity());
        assertEquals(128.0, record.getTotal(), 0.0001);
        assertEquals(1, loadItem(record).getAmount(), "item field must describe the type, not the quantity");
    }

    @Test
    void sellMaterial_recordsSale() {
        player.getInventory().addItem(new ItemStack(Material.BONE, 64));

        assertTrue(service.sell(player, Material.BONE, 64).success());

        assertEquals(1, records.size());
        assertEquals(64, records.get(0).getQuantity());
    }

    @Test
    void repositoryFailure_doesNotBreakTheSale() {
        final TransactionRepository failing = rec -> {
            throw new java.sql.SQLException("database unavailable");
        };
        var listener = new ShopTransactionPersistenceListener(failing);
        var event = new com.skyblockexp.ezshops.event.ShopSaleEvent(
                player, new ItemStack(Material.BONE, 1), 64, 128.0);

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> listener.onSale(event));
    }

    private static ItemStack loadItem(TransactionRecord record) {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.loadFromString(record.getItemYaml());
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
        return yaml.getItemStack("item");
    }
}

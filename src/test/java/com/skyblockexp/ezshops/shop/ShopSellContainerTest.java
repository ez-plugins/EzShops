package com.skyblockexp.ezshops.shop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.skyblockexp.ezshops.AbstractEzShopsTest;
import com.skyblockexp.ezshops.EzShopsPlugin;
import com.skyblockexp.ezshops.config.ShopMessageConfiguration;
import java.util.Optional;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** Tests for {@link ShopTransactionService#sellContainer(Player, Inventory, double)}. */
class ShopSellContainerTest extends AbstractEzShopsTest {

    private ShopTransactionService service(ShopPricingManager pm, Economy economy, EzShopsPlugin plugin) {
        return new ShopTransactionService(pm, economy, ShopMessageConfiguration.load(plugin).transactions());
    }

    private ShopPricingManager pricing() {
        final ShopPricingManager pm = Mockito.mock(ShopPricingManager.class);
        when(pm.getPrice(eq(Material.DIAMOND))).thenReturn(Optional.of(new ShopPrice(10.0, 5.0)));
        when(pm.estimateBulkTotal(eq(Material.DIAMOND), eq(4), any())).thenReturn(20.0);
        return pm;
    }

    private Economy economy(boolean success) {
        final Economy econ = Mockito.mock(Economy.class);
        final EconomyResponse.ResponseType type = success
                ? EconomyResponse.ResponseType.SUCCESS : EconomyResponse.ResponseType.FAILURE;
        when(econ.depositPlayer((OfflinePlayer) any(), anyDouble()))
                .thenReturn(new EconomyResponse(0.0, 0.0, type, success ? "ok" : "denied"));
        when(econ.format(anyDouble())).thenReturn("$0.00");
        return econ;
    }

    @Test
    void sellsOnlySellableItemsAndAppliesWandMultiplier() {
        loadProviderPlugin(Mockito.mock(Economy.class));
        final EzShopsPlugin plugin = loadPlugin(EzShopsPlugin.class);
        final Economy econ = economy(true);
        final ShopTransactionService svc = service(pricing(), econ, plugin);
        final Player player = server.addPlayer("seller");
        player.addAttachment(plugin, ShopTransactionService.PERMISSION_SELL, true);
        final Inventory chest = server.createInventory(null, 27);
        chest.setItem(0, new ItemStack(Material.DIAMOND, 4));
        chest.setItem(1, new ItemStack(Material.DIRT, 10));

        final ContainerSaleResult result = svc.sellContainer(player, chest, 1.5);

        assertTrue(result.isSold(), result.message());
        assertEquals(4, result.itemsSold());
        assertEquals(30.0, result.total(), 0.0001);
        verify(econ).depositPlayer((OfflinePlayer) any(), eq(30.0));
        assertNull(chest.getItem(0));
        assertNotNull(chest.getItem(1));
        assertEquals(10, chest.getItem(1).getAmount());
    }

    @Test
    void failedDepositLeavesContainerUntouched() {
        loadProviderPlugin(Mockito.mock(Economy.class));
        final EzShopsPlugin plugin = loadPlugin(EzShopsPlugin.class);
        final ShopTransactionService svc = service(pricing(), economy(false), plugin);
        final Player player = server.addPlayer("seller");
        player.addAttachment(plugin, ShopTransactionService.PERMISSION_SELL, true);
        final Inventory chest = server.createInventory(null, 27);
        chest.setItem(0, new ItemStack(Material.DIAMOND, 4));

        final ContainerSaleResult result = svc.sellContainer(player, chest, 1.0);

        assertEquals(ContainerSaleResult.Status.TRANSACTION_FAILED, result.status());
        assertNotNull(chest.getItem(0));
        assertEquals(4, chest.getItem(0).getAmount());
    }

    @Test
    void requiresSellPermissionAndSellableItems() {
        loadProviderPlugin(Mockito.mock(Economy.class));
        final EzShopsPlugin plugin = loadPlugin(EzShopsPlugin.class);
        final Economy econ = economy(true);
        final ShopTransactionService svc = service(pricing(), econ, plugin);
        final Inventory chest = server.createInventory(null, 27);
        chest.setItem(0, new ItemStack(Material.DIAMOND, 4));

        final Player noPermission = server.addPlayer("nope");
        assertEquals(ContainerSaleResult.Status.NO_PERMISSION, svc.sellContainer(noPermission, chest, 1.0).status());

        final Player seller = server.addPlayer("seller");
        seller.addAttachment(plugin, ShopTransactionService.PERMISSION_SELL, true);
        assertEquals(ContainerSaleResult.Status.NOTHING_SELLABLE,
                svc.sellContainer(seller, server.createInventory(null, 9), 1.0).status());
        assertFalse(svc.sellContainer(seller, server.createInventory(null, 9), 1.0).isSold());
        verify(econ, never()).depositPlayer((OfflinePlayer) any(), anyDouble());
    }
}

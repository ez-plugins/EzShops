package com.skyblockexp.ezshops.gui;

import com.skyblockexp.ezshops.AbstractEzShopsTest;
import com.skyblockexp.ezshops.EzShopsPlugin;
import com.skyblockexp.ezshops.bootstrap.CoreShopComponent;
import com.skyblockexp.ezshops.bootstrap.EzShopsRegistry;
import com.skyblockexp.ezshops.config.ShopMessageConfiguration;
import com.skyblockexp.ezshops.gui.shop.CategoryShopMenuHolder;
import com.skyblockexp.ezshops.gui.shop.MainShopMenuHolder;
import com.skyblockexp.ezshops.shop.ShopMenuLayout;
import com.skyblockexp.ezshops.shop.ShopPricingManager;
import com.skyblockexp.ezshops.shop.ShopTransactionService;
import java.lang.reflect.Field;
import java.util.List;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.scheduler.BukkitSchedulerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Opens a menu built from a hand-made layout (Main Shop with a Blocks subcategory) and clicks through it. */
class ShopSubcategoryNavigationTest extends AbstractEzShopsTest {

    private static final int BACK_SLOT = 49;
    private static final int CHILD_SLOT = 11;

    private EzShopsPlugin plugin;
    private ShopMenu menu;
    private NamespacedKey categoryKey;

    @BeforeEach
    void setUpMenu() throws Exception {
        loadProviderPlugin(mock(Economy.class));
        plugin = loadPlugin(EzShopsPlugin.class);
        assertNotNull(plugin);
        categoryKey = new NamespacedKey(plugin, "shop_category");

        CoreShopComponent core = EzShopsRegistry.current().getCoreShopComponent();
        ShopMenu original = (ShopMenu) field(core, CoreShopComponent.class, "shopMenu");
        ShopMessageConfiguration.GuiMessages gui =
                (ShopMessageConfiguration.GuiMessages) field(original, ShopMenu.class, "guiMessages");
        ShopMessageConfiguration.TransactionMessages.RestrictionMessages restrictions =
                (ShopMessageConfiguration.TransactionMessages.RestrictionMessages) field(original, ShopMenu.class,
                        "restrictionMessages");
        ShopTransactionService transactions =
                (ShopTransactionService) field(original, ShopMenu.class, "transactionService");

        ShopPricingManager pricing = mock(ShopPricingManager.class);
        when(pricing.getMenuLayout()).thenReturn(layout());

        HandlerList.unregisterAll(original);
        menu = new ShopMenu(plugin, pricing, transactions, null, false, gui, restrictions);
        server.getPluginManager().registerEvents(menu, plugin);
    }

    @Test
    void main_menu_only_lists_top_level_categories() {
        Player player = server.addPlayer("main-menu-player");
        menu.openMainMenu(player);

        Inventory top = player.getOpenInventory().getTopInventory();
        assertTrue(top.getHolder() instanceof MainShopMenuHolder);
        assertEquals("main", categoryAt(top, 4));
        assertNull(categoryAt(top, CHILD_SLOT), "subcategory must not appear in the main menu");
    }

    @Test
    void parent_menu_shows_subcategory_icon_at_its_slot() {
        Player player = server.addPlayer("parent-menu-player");
        menu.openMainMenu(player);

        click(player, 4);

        Inventory top = player.getOpenInventory().getTopInventory();
        assertEquals("main", ((CategoryShopMenuHolder) top.getHolder()).category().id());
        assertEquals("blocks", categoryAt(top, CHILD_SLOT));
    }

    @Test
    void clicking_subcategory_opens_it_and_back_returns_to_parent_then_main_menu() {
        Player player = server.addPlayer("navigation-player");
        menu.openMainMenu(player);

        click(player, 4);
        click(player, CHILD_SLOT);
        assertEquals("blocks", openCategoryId(player));

        click(player, BACK_SLOT);
        assertEquals("main", openCategoryId(player));

        click(player, BACK_SLOT);
        assertTrue(player.getOpenInventory().getTopInventory().getHolder() instanceof MainShopMenuHolder);
    }

    private void click(Player player, int slot) {
        InventoryClickEvent event = new InventoryClickEvent(player.getOpenInventory(),
                InventoryType.SlotType.CONTAINER, slot, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(event);
        ((BukkitSchedulerMock) server.getScheduler()).performOneTick();
    }

    private String openCategoryId(Player player) {
        Object holder = player.getOpenInventory().getTopInventory().getHolder();
        assertTrue(holder instanceof CategoryShopMenuHolder, "expected a category menu but got " + holder);
        return ((CategoryShopMenuHolder) holder).category().id();
    }

    private String categoryAt(Inventory inventory, int slot) {
        ItemStack stack = inventory.getItem(slot);
        if (stack == null || stack.getType() == Material.AIR || stack.getItemMeta() == null) {
            return null;
        }
        return stack.getItemMeta().getPersistentDataContainer().get(categoryKey, PersistentDataType.STRING);
    }

    private static Object field(Object target, Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static ShopMenuLayout layout() {
        ShopMenuLayout.ConfigurableButton back = new ShopMenuLayout.ConfigurableButton("back", BACK_SLOT,
                decoration(Material.ARROW, "Back"), ShopMenuLayout.ButtonAction.BACK, null, 1.0f, 1.0f, null);
        ShopMenuLayout.Category main = category("main", Material.CHEST, 4, null);
        ShopMenuLayout.Category blocks = category("blocks", Material.STONE, CHILD_SLOT, "main");
        return new ShopMenuLayout("Shop", 27, null, List.of(back), List.of(), List.of(main, blocks));
    }

    private static ShopMenuLayout.Category category(String id, Material icon, int slot, String parentId) {
        return new ShopMenuLayout.Category(id, id, decoration(icon, id), slot, id, 54, null, List.of(), true,
                List.of(), null, null, parentId);
    }

    private static ShopMenuLayout.ItemDecoration decoration(Material material, String name) {
        return new ShopMenuLayout.ItemDecoration(material, 1, name, List.of());
    }
}

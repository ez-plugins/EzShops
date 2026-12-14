package com.skyblockexp.ezshops.sellwand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.skyblockexp.ezshops.AbstractEzShopsTest;
import com.skyblockexp.ezshops.EzShopsPlugin;
import java.io.File;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.command.PluginCommand;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Verifies the sell wand feature is actually wired into the plugin lifecycle. */
class SellWandPluginWiringTest extends AbstractEzShopsTest {

    @Test
    void pluginRegistersSellWandCommandPermissionsAndDefaultConfig() {
        loadProviderPlugin(mock(Economy.class));
        final EzShopsPlugin plugin = loadPlugin(EzShopsPlugin.class);
        assertTrue(plugin.isEnabled());

        assertTrue(new File(plugin.getDataFolder(), "sellwands.yml").isFile(), "default sellwands.yml is seeded");
        final PluginCommand command = plugin.getCommand("sellwand");
        assertNotNull(command);
        assertInstanceOf(SellWandCommand.class, command.getExecutor());
        final java.util.Set<String> declared = new java.util.HashSet<>();
        for (org.bukkit.permissions.Permission permission : plugin.getDescription().getPermissions()) {
            declared.add(permission.getName());
        }
        assertTrue(declared.contains(SellWandCommand.PERMISSION_ADMIN));
        assertTrue(declared.contains(SellWandListener.PERMISSION_USE));
        assertTrue(declared.contains(SellWandAlertNotifier.PERMISSION_NOTIFY));
    }

    @Test
    void bundledConfigurationDefinesSeveralValidTypes() {
        loadProviderPlugin(mock(Economy.class));
        final EzShopsPlugin plugin = loadPlugin(EzShopsPlugin.class);
        final SellWandConfiguration config = SellWandConfiguration.from(
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new File(plugin.getDataFolder(), "sellwands.yml")),
                plugin.getLogger());
        assertTrue(config.isEnabled());
        assertEquals(3, config.types().size());
        assertTrue(config.type("creative").orElseThrow().isUnlimited());
        assertTrue(config.isAllowedContainer(org.bukkit.Material.CHEST));
    }

    @Test
    void givenWandThroughTheRealCommandIsTaggedAndUsable() {
        loadProviderPlugin(mock(Economy.class));
        final EzShopsPlugin plugin = loadPlugin(EzShopsPlugin.class);
        final PlayerMock admin = server.addPlayer("admin");
        admin.setOp(true);

        server.dispatchCommand(admin, "sellwand give admin basic 1");

        boolean found = false;
        for (ItemStack stack : admin.getInventory().getContents()) {
            if (stack != null && new SellWandItems(plugin).read(stack).isPresent()) {
                found = true;
                assertEquals("basic", new SellWandItems(plugin).read(stack).orElseThrow().typeId());
            }
        }
        assertTrue(found, "wand should be in the admin's inventory");
    }
}

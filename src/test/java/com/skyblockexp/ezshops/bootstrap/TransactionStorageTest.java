package com.skyblockexp.ezshops.bootstrap;

import com.skyblockexp.ezshops.AbstractEzShopsTest;
import com.skyblockexp.ezshops.EzShopsPlugin;
import com.skyblockexp.ezshops.event.ShopSaleEvent;
import java.io.File;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class TransactionStorageTest extends AbstractEzShopsTest {

    @BeforeEach
    void registerEconomy() {
        loadProviderPlugin(mock(Economy.class));
    }

    @Test
    void freshInstallRecordsSalesInYaml() {
        final EzShopsPlugin plugin = loadPlugin(EzShopsPlugin.class);
        assertEquals("yaml", plugin.getConfig().getString("player-shops.storage.type"));

        final Player player = recordSale();
        assertYamlSale(plugin, player);
    }

    @ParameterizedTest
    @ValueSource(strings = {"jaloquent", "mysql"})
    void unavailableSqlUsesYamlWithoutChangingConfiguredBackend(String backend) {
        final EzShopsPlugin plugin = loadPlugin(EzShopsPlugin.class,
                sqlConfig(backend, "jdbc:ezshops-test-unavailable:transactions"));

        final Player player = recordSale();
        assertYamlSale(plugin, player);
        assertEquals(backend, plugin.getConfig().getString("player-shops.storage.type"));
    }

    @Test
    void availableSqlRecordsSalesInTheDatabase() throws Exception {
        final String url = "jdbc:h2:mem:transaction_storage_" + UUID.randomUUID()
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        final EzShopsPlugin plugin = loadPlugin(EzShopsPlugin.class, sqlConfig("jaloquent", url));
        assertFalse(new File(plugin.getDataFolder(), "transactions.yml").exists());

        final Player player = recordSale();

        try (var connection = DriverManager.getConnection(url, "sa", "");
                var statement = connection.createStatement();
                var result = statement.executeQuery("SELECT player_uuid, quantity, total FROM ez_shop_transactions")) {
            assertTrue(result.next());
            assertEquals(player.getUniqueId().toString(), result.getString("player_uuid"));
            assertEquals(3, result.getInt("quantity"));
            assertEquals(7.5, result.getDouble("total"));
            assertFalse(result.next());
        }
    }

    private Player recordSale() {
        final Player player = server.addPlayer();
        server.getPluginManager().callEvent(new ShopSaleEvent(player, new ItemStack(Material.COBBLESTONE), 3, 7.5));
        return player;
    }

    private static void assertYamlSale(EzShopsPlugin plugin, Player player) {
        final var file = new File(plugin.getDataFolder(), "transactions.yml");
        final List<String> entries = YamlConfiguration.loadConfiguration(file).getStringList("transactions");
        assertEquals(1, entries.size());
        assertTrue(entries.get(0).contains("|SALE|" + player.getUniqueId() + "|3|7.5|"));
    }

    private static String sqlConfig(String backend, String url) {
        return """
                player-shops:
                  enabled: false
                  storage:
                    type: %s
                database:
                  url: "%s"
                  username: sa
                """.formatted(backend, url);
    }
}

package com.skyblockexp.ezshops.bootstrap;

import com.skyblockexp.ezshops.EzShopsPlugin;
import com.skyblockexp.ezshops.common.SchedulerAdapter;
import com.skyblockexp.ezshops.common.TaskHandle;
import com.skyblockexp.ezshops.sellwand.SellWandAlertNotifier;
import com.skyblockexp.ezshops.sellwand.SellWandCommand;
import com.skyblockexp.ezshops.sellwand.SellWandConfiguration;
import com.skyblockexp.ezshops.sellwand.SellWandItems;
import com.skyblockexp.ezshops.sellwand.SellWandListener;
import com.skyblockexp.ezshops.sellwand.SellWandService;
import com.skyblockexp.ezshops.sellwand.SellWandUsageStore;
import com.skyblockexp.ezshops.shop.ShopTransactionService;
import java.io.File;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.HandlerList;

/**
 * Wires the sell wand feature: {@code sellwands.yml}, the usage store, the right-click listener
 * and the {@code /sellwand} command. Must be enabled after {@link CoreShopComponent}.
 */
public final class SellWandComponent implements PluginComponent {

    private static final String CONFIG_FILE = "sellwands.yml";
    private static final String USAGE_FILE = "sellwand-usage.yml";
    /** Usage store autosave interval (30 seconds). */
    private static final long FLUSH_PERIOD_TICKS = 600L;

    private final CoreShopComponent coreComponent;

    private EzShopsPlugin plugin;
    private SellWandService service;
    private SellWandListener listener;
    private TaskHandle flushTask;

    public SellWandComponent(CoreShopComponent coreComponent) {
        this.coreComponent = coreComponent;
    }

    @Override
    public void enable(EzShopsPlugin plugin) {
        this.plugin = plugin;
        final ShopTransactionService transactionService = coreComponent.getTransactionService();
        if (transactionService == null) {
            plugin.getLogger().warning("[SellWands] Shop transaction service unavailable; sell wands disabled.");
            return;
        }

        final SellWandUsageStore store = new SellWandUsageStore(new File(plugin.getDataFolder(), USAGE_FILE),
                plugin.getLogger());
        store.load();
        final SellWandAlertNotifier notifier = new SellWandAlertNotifier(plugin.getLogger(),
                () -> service.configuration().messages());
        service = new SellWandService(new SellWandItems(plugin), store, transactionService::sellContainer,
                loadConfiguration(), notifier);
        listener = new SellWandListener(service, transactionService::formatCurrency);
        plugin.getServer().getPluginManager().registerEvents(listener, plugin);
        registerCommand();
        flushTask = SchedulerAdapter.runTaskTimerAsync(plugin, service::flush, FLUSH_PERIOD_TICKS, FLUSH_PERIOD_TICKS);
        plugin.getLogger().info("[SellWands] Loaded " + service.configuration().types().size() + " sell wand type(s).");
    }

    private SellWandConfiguration loadConfiguration() {
        final File file = new File(plugin.getDataFolder(), CONFIG_FILE);
        if (!file.isFile()) {
            plugin.saveResource(CONFIG_FILE, false);
        }
        return SellWandConfiguration.from(YamlConfiguration.loadConfiguration(file), plugin.getLogger());
    }

    private int reload() {
        final SellWandConfiguration configuration = loadConfiguration();
        service.setConfiguration(configuration);
        return configuration.types().size();
    }

    private void registerCommand() {
        final PluginCommand command = plugin.getCommand("sellwand");
        if (command == null) {
            plugin.getLogger().warning("[SellWands] 'sellwand' command not found in plugin.yml; /sellwand unavailable.");
            return;
        }
        final SellWandCommand executor = new SellWandCommand(plugin, service, this::reload);
        command.setExecutor(executor);
        command.setTabCompleter(executor);
    }

    @Override
    public void disable() {
        if (flushTask != null) {
            flushTask.cancel();
            flushTask = null;
        }
        if (listener != null) {
            HandlerList.unregisterAll(listener);
            listener = null;
        }
        if (service != null) {
            service.flush();
            service = null;
        }
    }
}

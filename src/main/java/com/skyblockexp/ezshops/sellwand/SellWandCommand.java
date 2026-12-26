package com.skyblockexp.ezshops.sellwand;

import com.skyblockexp.ezshops.common.SchedulerAdapter;
import org.bukkit.plugin.Plugin;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.IntSupplier;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Handles {@code /sellwand give|list|reload}. Only parses input and delegates to {@link SellWandService}.
 */
public final class SellWandCommand implements CommandExecutor, TabCompleter {

    private final Plugin plugin;
    public static final String PERMISSION_ADMIN = "ezshops.sellwand.admin";
    static final int MAX_GIVE_AMOUNT = 64;

    private final SellWandService service;
    private final IntSupplier reloader;

    /**
     * @param reloader reloads the configuration and returns the number of loaded wand types
     */
    public SellWandCommand(Plugin plugin, SellWandService service, IntSupplier reloader) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.service = Objects.requireNonNull(service, "service");
        this.reloader = Objects.requireNonNull(reloader, "reloader");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        final SellWandMessages messages = service.configuration().messages();
        if (!sender.hasPermission(PERMISSION_ADMIN)) {
            sender.sendMessage(messages.get("no-permission"));
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(messages.get("usage", "{label}", label));
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "give" -> handleGive(sender, label, args);
            case "list" -> handleList(sender);
            case "reload" -> sender.sendMessage(messages.get("reload-success", "{count}",
                    String.valueOf(reloader.getAsInt())));
            default -> sender.sendMessage(messages.get("usage", "{label}", label));
        }
        return true;
    }

    private void handleGive(CommandSender sender, String label, String[] args) {
        final SellWandMessages messages = service.configuration().messages();
        if (args.length < 3) {
            sender.sendMessage(messages.get("usage-give", "{label}", label));
            return;
        }
        final Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(messages.get("player-not-found", "{player}", args[1]));
            return;
        }
        final Optional<SellWandType> type = service.configuration().type(args[2]);
        if (type.isEmpty()) {
            sender.sendMessage(messages.get("unknown-type", "{type}", args[2]));
            return;
        }
        final Integer amount = args.length > 3 ? parsePositive(args[3]) : Integer.valueOf(1);
        final Integer uses = args.length > 4 ? parsePositive(args[4]) : Integer.valueOf(0);
        if (amount == null || uses == null) {
            sender.sendMessage(messages.get("invalid-number", "{value}", args.length > 4 && amount != null ? args[4] : args[3]));
            return;
        }
        final int count = Math.min(amount, MAX_GIVE_AMOUNT);
        final int wandUses = uses;
        SchedulerAdapter.runOwned(plugin, target,
                () -> giveWands(sender, target, type.get(), count, wandUses),
                () -> sender.sendMessage(messages.get("give-failed")));
    }

    private void giveWands(CommandSender sender, Player target, SellWandType type, int amount, int uses) {
        final SellWandMessages messages = service.configuration().messages();
        int given = 0;
        for (int i = 0; i < amount; i++) {
            final Optional<ItemStack> wand = service.issue(type, uses);
            if (wand.isEmpty()) {
                sender.sendMessage(messages.get("give-failed"));
                break;
            }
            final var leftovers = target.getInventory().addItem(wand.get());
            for (ItemStack leftover : leftovers.values()) {
                target.getWorld().dropItemNaturally(target.getLocation(), leftover);
            }
            given++;
        }
        if (given == 0) {
            return;
        }
        final String name = org.bukkit.ChatColor.translateAlternateColorCodes('&', type.displayName());
        sender.sendMessage(messages.get("give-success", "{amount}", String.valueOf(given),
                "{wand}", name, "{player}", target.getName()));
        target.sendMessage(messages.get("give-received", "{amount}", String.valueOf(given), "{wand}", name));
    }

    private void handleList(CommandSender sender) {
        final SellWandMessages messages = service.configuration().messages();
        sender.sendMessage(messages.get("list-header"));
        for (SellWandType type : service.configuration().types().values()) {
            final String uses = type.isUnlimited() ? messages.get("uses-unlimited") : String.valueOf(type.maxUses());
            sender.sendMessage(messages.get("list-entry", "{id}", type.id(), "{name}", type.displayName(),
                    "{uses}", uses, "{multiplier}", String.valueOf(type.multiplier())));
        }
    }

    private static Integer parsePositive(String raw) {
        try {
            final int value = Integer.parseInt(raw);
            return value > 0 ? value : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERMISSION_ADMIN)) {
            return List.of();
        }
        final List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(List.of("give", "list", "reload"));
        } else if (args.length == 2 && "give".equalsIgnoreCase(args[0])) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                options.add(online.getName());
            }
        } else if (args.length == 3 && "give".equalsIgnoreCase(args[0])) {
            options.addAll(service.configuration().types().keySet());
        } else if (args.length == 4 && "give".equalsIgnoreCase(args[0])) {
            options.addAll(List.of("1", "5", "16"));
        }
        final String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(prefix));
        return options;
    }
}

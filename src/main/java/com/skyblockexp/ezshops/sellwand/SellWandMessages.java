package com.skyblockexp.ezshops.sellwand;

import com.skyblockexp.ezshops.common.MessageUtil;
import java.util.HashMap;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Player-facing sell wand messages loaded from the {@code messages} section of {@code sellwands.yml}.
 * Missing keys fall back to the built-in English defaults.
 */
public final class SellWandMessages {

    private static final Map<String, String> DEFAULTS = Map.ofEntries(
            Map.entry("players-only", "&cOnly players can use this command."),
            Map.entry("no-permission", "&cYou do not have permission to do that."),
            Map.entry("no-use-permission", "&cYou do not have permission to use sell wands."),
            Map.entry("invalid-wand", "&cThis sell wand is invalid or has already been used up."),
            Map.entry("unknown-wand-type", "&cThis sell wand type no longer exists."),
            Map.entry("cooldown", "&cPlease wait &e{seconds}s &cbefore using the sell wand again."),
            Map.entry("nothing-sellable", "&cThere is nothing sellable in that container."),
            Map.entry("sell-failed", "&cThe sale failed. Nothing was taken from the container."),
            Map.entry("sold", "&aSold &b{items}&a items for &6{total}&a. &7Uses left: &e{uses}"),
            Map.entry("wand-broken", "&cYour sell wand has run out of uses and broke."),
            Map.entry("uses-unlimited", "Unlimited"),
            Map.entry("usage", "&eUsage: /{label} <give|list|reload> ..."),
            Map.entry("usage-give", "&eUsage: /{label} give <player> <type> [amount] [uses]"),
            Map.entry("unknown-type", "&cUnknown sell wand type: &e{type}"),
            Map.entry("player-not-found", "&cPlayer not found: &e{player}"),
            Map.entry("invalid-number", "&cInvalid number: &e{value}"),
            Map.entry("give-success", "&aGave &b{amount}x {wand}&a to &b{player}&a."),
            Map.entry("give-received", "&aYou received &b{amount}x {wand}&a."),
            Map.entry("give-failed", "&cCould not create the sell wand. See the console for details."),
            Map.entry("list-header", "&6Sell wand types:"),
            Map.entry("list-entry", "&e{id} &7- {name} &7(uses: &f{uses}&7, multiplier: &f{multiplier}x&7)"),
            Map.entry("reload-success", "&aReloaded {count} sell wand type(s)."),
            Map.entry("alert-duplicate-copy",
                    "&c[SellWands] &e{player} &cused a stale copy of sell wand &e{type} &7({wand}) &cat &f{location}&c - possible duplicate."),
            Map.entry("alert-unregistered-wand",
                    "&c[SellWands] &e{player} &cused an unregistered or used-up sell wand &e{type} &7({wand}) &cat &f{location}&c - forged or duplicated."),
            Map.entry("alert-malformed-tag",
                    "&c[SellWands] &e{player} &cused a sell wand with a malformed tag at &f{location}&c."),
            Map.entry("disabled", "&cSell wands are disabled on this server."));

    private final Map<String, String> overrides;

    public SellWandMessages(ConfigurationSection section) {
        final Map<String, String> loaded = new HashMap<>();
        if (section != null) {
            for (String key : DEFAULTS.keySet()) {
                final String value = section.getString(key);
                if (value != null) {
                    loaded.put(key, value);
                }
            }
        }
        this.overrides = Map.copyOf(loaded);
    }

    /**
     * Returns the colorized message for {@code key} with placeholders replaced.
     *
     * @param key          message key
     * @param placeholders alternating placeholder/value pairs, e.g. {@code "{player}", "Steve"}
     */
    public String get(String key, String... placeholders) {
        String template = overrides.get(key);
        if (template == null) {
            template = DEFAULTS.getOrDefault(key, key);
        }
        for (int i = 0; i + 1 < placeholders.length; i += 2) {
            template = template.replace(placeholders[i], placeholders[i + 1] == null ? "" : placeholders[i + 1]);
        }
        return MessageUtil.translateColors(template);
    }
}

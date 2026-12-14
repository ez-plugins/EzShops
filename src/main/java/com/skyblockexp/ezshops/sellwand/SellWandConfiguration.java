package com.skyblockexp.ezshops.sellwand;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Immutable, validated snapshot of {@code sellwands.yml}. All numeric values are clamped on load so
 * that callers never see unsafe limits.
 */
public final class SellWandConfiguration {

    public static final int MAX_WAND_TYPES = 100;
    public static final int MAX_USES_LIMIT = 1_000_000;
    public static final double MIN_MULTIPLIER = 0.01D;
    public static final double MAX_MULTIPLIER = 1_000.0D;
    public static final double MAX_COOLDOWN_SECONDS = 3_600.0D;

    private static final Pattern VALID_ID = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final List<String> DEFAULT_CONTAINERS = List.of("CHEST", "TRAPPED_CHEST", "BARREL");

    private final boolean enabled;
    private final Map<String, SellWandType> types;
    private final Set<Material> allowedContainers;
    private final SellWandMessages messages;

    private SellWandConfiguration(boolean enabled, Map<String, SellWandType> types,
            Set<Material> allowedContainers, SellWandMessages messages) {
        this.enabled = enabled;
        this.types = Collections.unmodifiableMap(types);
        this.allowedContainers = Collections.unmodifiableSet(allowedContainers);
        this.messages = messages;
    }

    /** Parses the configuration, logging and skipping invalid entries instead of failing. */
    public static SellWandConfiguration from(ConfigurationSection root, Logger logger) {
        if (root == null) {
            return new SellWandConfiguration(false, Map.of(), EnumSet.noneOf(Material.class), new SellWandMessages(null));
        }
        final boolean enabled = root.getBoolean("enabled", true);
        final Set<Material> containers = parseContainers(root.getStringList("allowed-containers"), logger);
        final Map<String, SellWandType> types = parseTypes(root.getConfigurationSection("sellwands"), logger);
        final SellWandMessages messages = new SellWandMessages(root.getConfigurationSection("messages"));
        return new SellWandConfiguration(enabled, types, containers, messages);
    }

    private static Set<Material> parseContainers(List<String> names, Logger logger) {
        final Set<Material> containers = EnumSet.noneOf(Material.class);
        final List<String> source = names == null || names.isEmpty() ? DEFAULT_CONTAINERS : names;
        for (String name : source) {
            final Material material = name == null ? null : Material.matchMaterial(name.trim());
            if (material == null || !material.isBlock()) {
                logger.warning("[SellWands] Ignoring invalid container material '" + name + "'.");
                continue;
            }
            containers.add(material);
        }
        return containers;
    }

    private static Map<String, SellWandType> parseTypes(ConfigurationSection section, Logger logger) {
        final Map<String, SellWandType> parsed = new LinkedHashMap<>();
        if (section == null) {
            return parsed;
        }
        for (String rawId : section.getKeys(false)) {
            if (parsed.size() >= MAX_WAND_TYPES) {
                logger.warning("[SellWands] Maximum of " + MAX_WAND_TYPES + " sell wand types reached; ignoring the rest.");
                break;
            }
            final ConfigurationSection typeSection = section.getConfigurationSection(rawId);
            final Optional<SellWandType> type = parseType(rawId, typeSection, logger);
            type.ifPresent(value -> parsed.put(value.id(), value));
        }
        return parsed;
    }

    private static Optional<SellWandType> parseType(String rawId, ConfigurationSection section, Logger logger) {
        final String id = rawId == null ? "" : rawId.toLowerCase(Locale.ROOT);
        if (!VALID_ID.matcher(id).matches()) {
            logger.warning("[SellWands] Skipping sell wand '" + rawId + "': id must match [a-z0-9_-]{1,32}.");
            return Optional.empty();
        }
        if (section == null) {
            logger.warning("[SellWands] Skipping sell wand '" + id + "': not a section.");
            return Optional.empty();
        }
        final Material material = Material.matchMaterial(section.getString("material", "BLAZE_ROD"));
        if (material == null || material.isAir() || !material.isItem()) {
            logger.warning("[SellWands] Skipping sell wand '" + id + "': invalid material.");
            return Optional.empty();
        }
        final List<String> lore = new ArrayList<>(section.getStringList("lore"));
        return Optional.of(new SellWandType(
                id,
                material,
                section.getString("display-name", "&6Sell Wand"),
                lore,
                clampUses(section.getInt("max-uses", 100)),
                clampMultiplier(section.getDouble("multiplier", 1.0D)),
                cooldownMillis(section.getDouble("cooldown-seconds", 1.0D)),
                section.getBoolean("glow", true)));
    }

    static int clampUses(int configured) {
        if (configured < 0) {
            return SellWandType.UNLIMITED;
        }
        return Math.max(1, Math.min(MAX_USES_LIMIT, configured));
    }

    static double clampMultiplier(double configured) {
        if (!Double.isFinite(configured)) {
            return 1.0D;
        }
        return Math.max(MIN_MULTIPLIER, Math.min(MAX_MULTIPLIER, configured));
    }

    static long cooldownMillis(double seconds) {
        if (!Double.isFinite(seconds) || seconds <= 0.0D) {
            return 0L;
        }
        return Math.round(Math.min(MAX_COOLDOWN_SECONDS, seconds) * 1000.0D);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Optional<SellWandType> type(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(types.get(id.toLowerCase(Locale.ROOT)));
    }

    public Map<String, SellWandType> types() {
        return types;
    }

    public boolean isAllowedContainer(Material material) {
        return material != null && allowedContainers.contains(material);
    }

    public SellWandMessages messages() {
        return messages;
    }
}

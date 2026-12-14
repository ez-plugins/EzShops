package com.skyblockexp.ezshops.sellwand;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Server-side source of truth for every issued sell wand.
 *
 * <p>This is the anti-dupe mechanism: an item only carries a random wand id, while the remaining
 * uses live here. A duplicated item shares the same id and therefore the same pool of uses, so
 * duplicating a wand never creates extra uses. A wand id that is not registered here (forged,
 * already exhausted, or from a wiped store) is rejected.
 *
 * <p>All methods are thread-safe. Changes are kept in memory and written by {@link #flush()}.
 */
public final class SellWandUsageStore {

    private static final String ROOT = "wands";

    private final File file;
    private final Logger logger;
    private final Map<UUID, Integer> remaining = new HashMap<>();
    private boolean dirty;

    public SellWandUsageStore(File file, Logger logger) {
        this.file = Objects.requireNonNull(file, "file");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    /** Loads the store from disk, replacing any in-memory state. Missing files are treated as empty. */
    public synchronized void load() {
        remaining.clear();
        dirty = false;
        if (!file.isFile()) {
            return;
        }
        final ConfigurationSection section = YamlConfiguration.loadConfiguration(file).getConfigurationSection(ROOT);
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            final UUID id = parseId(key);
            if (id != null) {
                remaining.put(id, section.getInt(key, 0));
            }
        }
    }

    /**
     * Registers a freshly issued wand.
     *
     * @param id   the wand id written onto the item
     * @param uses initial uses, or {@link SellWandType#UNLIMITED}
     */
    public synchronized void register(UUID id, int uses) {
        Objects.requireNonNull(id, "id");
        remaining.put(id, uses < 0 ? SellWandType.UNLIMITED : uses);
        dirty = true;
    }

    /** Returns the remaining uses of a wand, or empty when the id is unknown or exhausted. */
    public synchronized OptionalInt remaining(UUID id) {
        final Integer value = id == null ? null : remaining.get(id);
        return value == null ? OptionalInt.empty() : OptionalInt.of(value);
    }

    /**
     * Consumes one use. The entry is removed once it reaches zero so later copies are rejected.
     *
     * @return remaining uses after consumption ({@link SellWandType#UNLIMITED} for unlimited wands),
     *         or empty if the wand is unknown or already exhausted
     */
    public synchronized OptionalInt consume(UUID id) {
        final Integer value = id == null ? null : remaining.get(id);
        if (value == null || value == 0) {
            return OptionalInt.empty();
        }
        if (value == SellWandType.UNLIMITED) {
            return OptionalInt.of(SellWandType.UNLIMITED);
        }
        final int left = value - 1;
        if (left <= 0) {
            remaining.remove(id);
        } else {
            remaining.put(id, left);
        }
        dirty = true;
        return OptionalInt.of(Math.max(0, left));
    }

    /** Restores one use, for example when a sale fails after the use was reserved. */
    public synchronized void refund(UUID id) {
        if (id == null) {
            return;
        }
        final Integer value = remaining.get(id);
        if (value != null && value == SellWandType.UNLIMITED) {
            return;
        }
        remaining.merge(id, 1, Integer::sum);
        dirty = true;
    }

    public synchronized int size() {
        return remaining.size();
    }

    /** Writes pending changes to disk. Safe to call repeatedly; does nothing when unchanged. */
    public void flush() {
        final YamlConfiguration yaml = new YamlConfiguration();
        synchronized (this) {
            if (!dirty) {
                return;
            }
            for (Map.Entry<UUID, Integer> entry : remaining.entrySet()) {
                yaml.set(ROOT + "." + entry.getKey(), entry.getValue());
            }
            dirty = false;
        }
        try {
            final File parent = file.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                throw new IOException("Unable to create " + parent);
            }
            yaml.save(file);
        } catch (IOException ex) {
            synchronized (this) {
                dirty = true;
            }
            logger.log(Level.SEVERE, "[SellWands] Failed to save " + file.getName(), ex);
        }
    }

    private static UUID parseId(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}

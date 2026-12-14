package com.skyblockexp.ezshops.sellwand;

import java.util.List;
import org.bukkit.Material;

/**
 * Immutable definition of one configurable sell wand type.
 *
 * @param id             lowercase identifier used in commands and item tags
 * @param material       item material of the wand
 * @param displayName    display name (legacy color codes, not yet colorized)
 * @param lore           lore lines; supports {@code {uses}}, {@code {max-uses}} and {@code {multiplier}}
 * @param maxUses        number of containers the wand can sell, or {@link #UNLIMITED}
 * @param multiplier     extra sell price multiplier applied on top of other boosts
 * @param cooldownMillis minimum time between two uses by the same player
 * @param glow           whether the wand shows an enchantment glint
 */
public record SellWandType(
        String id,
        Material material,
        String displayName,
        List<String> lore,
        int maxUses,
        double multiplier,
        long cooldownMillis,
        boolean glow) {

    /** Marker value for {@link #maxUses()} meaning the wand never breaks. */
    public static final int UNLIMITED = -1;

    public SellWandType {
        lore = lore == null ? List.of() : List.copyOf(lore);
    }

    public boolean isUnlimited() {
        return maxUses == UNLIMITED;
    }
}

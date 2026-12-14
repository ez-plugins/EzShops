package com.skyblockexp.ezshops.sellwand;

import com.skyblockexp.ezshops.common.MessageUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Creates and reads sell wand items. Every wand carries a type tag and a unique wand id tag; the
 * id is what {@link SellWandUsageStore} uses to prevent duplicated wands from gaining extra uses.
 */
public final class SellWandItems {

    /** The tags read from a sell wand item. */
    public record WandTag(String typeId, UUID wandId, int usesMirror) {

        /** Value of {@link #usesMirror()} when the item has no uses tag. */
        public static final int NO_MIRROR = Integer.MIN_VALUE;
    }

    private final NamespacedKey typeKey;
    private final NamespacedKey idKey;
    private final NamespacedKey usesKey;

    public SellWandItems(Plugin plugin) {
        this(Objects.requireNonNull(plugin, "plugin").getName().toLowerCase(Locale.ROOT));
    }

    /** @param namespace namespace for the item tags, normally the lowercase plugin name */
    public SellWandItems(String namespace) {
        Objects.requireNonNull(namespace, "namespace");
        this.typeKey = new NamespacedKey(namespace, "sellwand_type");
        this.idKey = new NamespacedKey(namespace, "sellwand_id");
        this.usesKey = new NamespacedKey(namespace, "sellwand_uses");
    }

    /**
     * Builds a tagged wand item.
     *
     * @param type   the wand type
     * @param wandId the unique id to write onto the item
     * @param uses   the uses to display (use {@link SellWandType#UNLIMITED} for unlimited)
     * @return the item, or empty if the item meta is not available for the material
     */
    public Optional<ItemStack> create(SellWandType type, UUID wandId, int uses) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(wandId, "wandId");
        final ItemStack item = new ItemStack(type.material(), 1);
        final ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return Optional.empty();
        }
        final PersistentDataContainer data = meta.getPersistentDataContainer();
        data.set(typeKey, PersistentDataType.STRING, type.id());
        data.set(idKey, PersistentDataType.STRING, wandId.toString());
        data.set(usesKey, PersistentDataType.INTEGER, uses);
        meta.setDisplayName(MessageUtil.translateColors(type.displayName()));
        meta.setLore(renderLore(type, uses));
        if (type.glow()) {
            applyGlow(meta);
        }
        item.setItemMeta(meta);
        return Optional.of(item);
    }

    /** Reads the wand tags from an item, or empty when the item is not a well-formed sell wand. */
    public Optional<WandTag> read(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) {
            return Optional.empty();
        }
        final ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return Optional.empty();
        }
        final PersistentDataContainer data = meta.getPersistentDataContainer();
        final String typeId = data.get(typeKey, PersistentDataType.STRING);
        final String rawId = data.get(idKey, PersistentDataType.STRING);
        if (typeId == null || rawId == null) {
            return Optional.empty();
        }
        try {
            final Integer mirror = data.get(usesKey, PersistentDataType.INTEGER);
            return Optional.of(new WandTag(typeId, UUID.fromString(rawId),
                    mirror == null ? WandTag.NO_MIRROR : mirror));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    /** Returns true when the item carries any sell wand tag, even a malformed one. */
    public boolean hasAnyTag(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) {
            return false;
        }
        final ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }
        final PersistentDataContainer data = meta.getPersistentDataContainer();
        return data.has(typeKey, PersistentDataType.STRING) || data.has(idKey, PersistentDataType.STRING);
    }

    /** Rewrites the lore so the displayed uses match {@code uses}. */
    public void updateUses(ItemStack item, SellWandType type, int uses) {
        if (item == null || type == null || !item.hasItemMeta()) {
            return;
        }
        final ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        meta.getPersistentDataContainer().set(usesKey, PersistentDataType.INTEGER, uses);
        meta.setLore(renderLore(type, uses));
        item.setItemMeta(meta);
    }

    private List<String> renderLore(SellWandType type, int uses) {
        final String usesText = uses < 0 ? "∞" : String.valueOf(uses);
        final String maxText = type.isUnlimited() ? "∞" : String.valueOf(type.maxUses());
        final List<String> lore = new ArrayList<>(type.lore().size());
        for (String line : type.lore()) {
            lore.add(MessageUtil.translateColors(line
                    .replace("{uses}", usesText)
                    .replace("{max-uses}", maxText)
                    .replace("{multiplier}", String.valueOf(type.multiplier()))));
        }
        return lore;
    }

    private void applyGlow(ItemMeta meta) {
        final Enchantment glint = Enchantment.getByKey(NamespacedKey.minecraft("unbreaking"));
        if (glint == null) {
            return;
        }
        meta.addEnchant(glint, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
    }
}

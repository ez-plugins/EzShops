package com.skyblockexp.ezshops.sellwand;

import com.skyblockexp.ezshops.shop.ContainerSaleResult;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * Business rules for sell wands: issuing wands, validating them against the usage store and
 * consuming uses. Contains no player-facing text.
 */
public final class SellWandService {

    /** Sells the contents of a container; implemented by the shop transaction service. */
    @FunctionalInterface
    public interface ContainerSeller {
        ContainerSaleResult sell(Player player, Inventory container, double multiplier);
    }

    private final SellWandItems items;
    private final SellWandUsageStore store;
    private final ContainerSeller seller;
    private final SellWandAlerts alerts;
    private final Map<UUID, Long> lastUse = new ConcurrentHashMap<>();
    private volatile SellWandConfiguration configuration;

    public SellWandService(SellWandItems items, SellWandUsageStore store, ContainerSeller seller,
            SellWandConfiguration configuration) {
        this(items, store, seller, configuration, SellWandAlerts.NONE);
    }

    public SellWandService(SellWandItems items, SellWandUsageStore store, ContainerSeller seller,
            SellWandConfiguration configuration, SellWandAlerts alerts) {
        this.alerts = Objects.requireNonNull(alerts, "alerts");
        this.items = Objects.requireNonNull(items, "items");
        this.store = Objects.requireNonNull(store, "store");
        this.seller = Objects.requireNonNull(seller, "seller");
        this.configuration = Objects.requireNonNull(configuration, "configuration");
    }

    public SellWandConfiguration configuration() {
        return configuration;
    }

    public void setConfiguration(SellWandConfiguration configuration) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
    }

    /**
     * Creates and registers a new wand.
     *
     * @param type         the wand type
     * @param usesOverride positive value to override the configured uses, otherwise the type default is used
     * @return the tagged item, or empty if it could not be created (nothing is registered then)
     */
    public Optional<ItemStack> issue(SellWandType type, int usesOverride) {
        Objects.requireNonNull(type, "type");
        final int uses = resolveUses(type, usesOverride);
        final UUID wandId = UUID.randomUUID();
        final Optional<ItemStack> item = items.create(type, wandId, uses);
        item.ifPresent(created -> store.register(wandId, uses));
        return item;
    }

    private int resolveUses(SellWandType type, int usesOverride) {
        if (usesOverride > 0) {
            return Math.min(usesOverride, SellWandConfiguration.MAX_USES_LIMIT);
        }
        return type.maxUses();
    }

    /** Returns true when the item carries any sell wand tag (valid or not). */
    public boolean isWandItem(ItemStack item) {
        return items.hasAnyTag(item);
    }

    /**
     * Uses {@code wand} on {@code container}. A use is only consumed when the sale succeeds.
     *
     * @param nowMillis current time, used for cooldowns
     */
    public SellWandUseResult use(Player player, ItemStack wand, Inventory container, long nowMillis) {
        Objects.requireNonNull(player, "player");
        final SellWandConfiguration config = configuration;
        if (!config.isEnabled()) {
            return SellWandUseResult.of(SellWandUseResult.Status.DISABLED);
        }
        final Optional<SellWandItems.WandTag> tag = items.read(wand);
        if (tag.isEmpty()) {
            if (!items.hasAnyTag(wand)) {
                return SellWandUseResult.of(SellWandUseResult.Status.NOT_A_WAND);
            }
            raiseAlert(SellWandAlert.Reason.MALFORMED_TAG, player, null, null);
            return SellWandUseResult.of(SellWandUseResult.Status.INVALID_WAND);
        }
        final Optional<SellWandType> type = config.type(tag.get().typeId());
        if (type.isEmpty()) {
            return SellWandUseResult.of(SellWandUseResult.Status.UNKNOWN_TYPE);
        }
        final OptionalInt registered = store.remaining(tag.get().wandId());
        if (registered.isEmpty()) {
            raiseAlert(SellWandAlert.Reason.UNREGISTERED_WAND, player, tag.get().wandId(), tag.get().typeId());
            return SellWandUseResult.of(SellWandUseResult.Status.INVALID_WAND);
        }
        detectStaleCopy(player, tag.get(), registered.getAsInt());
        final long cooldownLeft = cooldownRemaining(player, type.get(), nowMillis);
        if (cooldownLeft > 0L) {
            return new SellWandUseResult(SellWandUseResult.Status.COOLDOWN, null, 0, cooldownLeft);
        }
        return sellAndConsume(player, wand, container, type.get(), tag.get().wandId(), nowMillis);
    }

    /**
     * The item mirrors the remaining uses at the moment it was last used. If the server has fewer
     * uses left than the item claims, another copy of this wand was used in the meantime.
     */
    private void detectStaleCopy(Player player, SellWandItems.WandTag tag, int registeredUses) {
        if (registeredUses == SellWandType.UNLIMITED || tag.usesMirror() == SellWandItems.WandTag.NO_MIRROR) {
            return;
        }
        if (tag.usesMirror() > registeredUses) {
            raiseAlert(SellWandAlert.Reason.DUPLICATE_COPY, player, tag.wandId(), tag.typeId());
        }
    }

    private void raiseAlert(SellWandAlert.Reason reason, Player player, UUID wandId, String typeId) {
        final org.bukkit.Location at = player.getLocation();
        final String where = at == null || at.getWorld() == null
                ? "unknown"
                : at.getWorld().getName() + " " + at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ();
        alerts.raise(new SellWandAlert(reason, player.getUniqueId(), player.getName(), wandId, typeId, where));
    }

    private SellWandUseResult sellAndConsume(Player player, ItemStack wand, Inventory container,
            SellWandType type, UUID wandId, long nowMillis) {
        final OptionalInt left = store.consume(wandId);
        if (left.isEmpty()) {
            return SellWandUseResult.of(SellWandUseResult.Status.INVALID_WAND);
        }
        final ContainerSaleResult sale = seller.sell(player, container, type.multiplier());
        if (!sale.isSold()) {
            store.refund(wandId);
            return new SellWandUseResult(SellWandUseResult.Status.SALE_FAILED, sale, 0, 0L);
        }
        lastUse.put(player.getUniqueId(), nowMillis);
        final int usesLeft = left.getAsInt();
        if (usesLeft != 0) {
            items.updateUses(wand, type, usesLeft);
        }
        return new SellWandUseResult(SellWandUseResult.Status.SOLD, sale, usesLeft, 0L);
    }

    private long cooldownRemaining(Player player, SellWandType type, long nowMillis) {
        if (type.cooldownMillis() <= 0L) {
            return 0L;
        }
        final Long last = lastUse.get(player.getUniqueId());
        if (last == null) {
            return 0L;
        }
        return Math.max(0L, last + type.cooldownMillis() - nowMillis);
    }

    /** Forgets cooldown state for a player, for example when they disconnect. */
    public void clearCooldown(UUID playerId) {
        if (playerId != null) {
            lastUse.remove(playerId);
        }
    }

    public void flush() {
        store.flush();
    }
}

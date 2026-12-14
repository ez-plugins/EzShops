package com.skyblockexp.ezshops.sellwand;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Logs sell wand alerts to the console and notifies online players holding
 * {@value #PERMISSION_NOTIFY}. Repeated identical alerts are throttled so a player spamming a
 * duplicated wand cannot flood staff chat.
 */
public final class SellWandAlertNotifier implements SellWandAlerts {

    public static final String PERMISSION_NOTIFY = "ezshops.sellwand.notify";
    static final long THROTTLE_MILLIS = 30_000L;
    static final int MAX_TRACKED_ALERTS = 1_000;

    private final Logger logger;
    private final Supplier<SellWandMessages> messages;
    private final LongSupplier clock;
    private final Map<String, Long> lastAlert = new HashMap<>();

    public SellWandAlertNotifier(Logger logger, Supplier<SellWandMessages> messages) {
        this(logger, messages, System::currentTimeMillis);
    }

    SellWandAlertNotifier(Logger logger, Supplier<SellWandMessages> messages, LongSupplier clock) {
        this.logger = Objects.requireNonNull(logger, "logger");
        this.messages = Objects.requireNonNull(messages, "messages");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void raise(SellWandAlert alert) {
        if (alert == null || isThrottled(alert)) {
            return;
        }
        final String text = format(alert);
        logger.warning(org.bukkit.ChatColor.stripColor(text));
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission(PERMISSION_NOTIFY)) {
                online.sendMessage(text);
            }
        }
    }

    private synchronized boolean isThrottled(SellWandAlert alert) {
        final long now = clock.getAsLong();
        if (lastAlert.size() >= MAX_TRACKED_ALERTS) {
            lastAlert.clear();
        }
        final String key = alert.reason() + "|" + alert.playerId() + "|" + alert.wandId();
        final Long previous = lastAlert.get(key);
        if (previous != null && now - previous < THROTTLE_MILLIS) {
            return true;
        }
        lastAlert.put(key, now);
        return false;
    }

    String format(SellWandAlert alert) {
        final String key = switch (alert.reason()) {
            case DUPLICATE_COPY -> "alert-duplicate-copy";
            case UNREGISTERED_WAND -> "alert-unregistered-wand";
            case MALFORMED_TAG -> "alert-malformed-tag";
        };
        return messages.get().get(key,
                "{player}", alert.playerName(),
                "{type}", alert.typeId() == null ? "?" : alert.typeId(),
                "{wand}", alert.wandId() == null ? "?" : alert.wandId().toString(),
                "{location}", alert.location());
    }
}

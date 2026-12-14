package com.skyblockexp.ezshops.sellwand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.skyblockexp.ezshops.AbstractEzShopsTest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class SellWandAlertNotifierTest extends AbstractEzShopsTest {

    private final List<String> logged = new ArrayList<>();
    private final AtomicLong clock = new AtomicLong(1_000L);
    private SellWandAlertNotifier notifier;
    private PlayerMock staff;
    private PlayerMock regular;

    @BeforeEach
    void setUp() {
        final Logger logger = Logger.getLogger("SellWandAlertNotifierTest-" + UUID.randomUUID());
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel() == Level.WARNING) {
                    logged.add(record.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        notifier = new SellWandAlertNotifier(logger, () -> new SellWandMessages(null), clock::get);
        staff = server.addPlayer("staff");
        staff.addAttachment(pluginForPermissions(), SellWandAlertNotifier.PERMISSION_NOTIFY, true);
        regular = server.addPlayer("regular");
    }

    private JavaPlugin pluginForPermissions() {
        return org.mockbukkit.mockbukkit.MockBukkit.createMockPlugin();
    }

    private static SellWandAlert alert(SellWandAlert.Reason reason, UUID player, UUID wand) {
        return new SellWandAlert(reason, player, "Cheater", wand, "basic", "world 1 64 2");
    }

    @Test
    void notifiesOnlyPermittedPlayersAndLogsToConsole() {
        final UUID wand = UUID.randomUUID();
        notifier.raise(alert(SellWandAlert.Reason.DUPLICATE_COPY, UUID.randomUUID(), wand));

        final String message = staff.nextMessage();
        assertNotNull(message);
        assertTrue(message.contains("Cheater"));
        assertTrue(message.contains("basic"));
        assertTrue(message.contains(wand.toString()));
        assertTrue(message.contains("world 1 64 2"));
        assertNull(regular.nextMessage());
        assertEquals(1, logged.size());
        assertTrue(logged.get(0).contains("Cheater"));
        assertTrue(!logged.get(0).contains("§"), "console log must not contain color codes");
    }

    @Test
    void usesADistinctMessagePerReason() {
        final UUID player = UUID.randomUUID();
        final String duplicate = notifier.format(alert(SellWandAlert.Reason.DUPLICATE_COPY, player, null));
        final String unregistered = notifier.format(alert(SellWandAlert.Reason.UNREGISTERED_WAND, player, null));
        final String malformed = notifier.format(alert(SellWandAlert.Reason.MALFORMED_TAG, player, null));
        assertTrue(duplicate.contains("stale copy"));
        assertTrue(unregistered.contains("unregistered"));
        assertTrue(malformed.contains("malformed"));
    }

    @Test
    void throttlesRepeatedIdenticalAlertsUntilTheWindowPasses() {
        final UUID player = UUID.randomUUID();
        final UUID wand = UUID.randomUUID();
        notifier.raise(alert(SellWandAlert.Reason.DUPLICATE_COPY, player, wand));
        notifier.raise(alert(SellWandAlert.Reason.DUPLICATE_COPY, player, wand));
        assertEquals(1, logged.size());

        notifier.raise(alert(SellWandAlert.Reason.UNREGISTERED_WAND, player, wand));
        assertEquals(2, logged.size(), "different reason is not throttled");

        clock.addAndGet(SellWandAlertNotifier.THROTTLE_MILLIS + 1);
        notifier.raise(alert(SellWandAlert.Reason.DUPLICATE_COPY, player, wand));
        assertEquals(3, logged.size());
    }

    @Test
    void nullAlertIsIgnored() {
        notifier.raise(null);
        assertTrue(logged.isEmpty());
    }
}

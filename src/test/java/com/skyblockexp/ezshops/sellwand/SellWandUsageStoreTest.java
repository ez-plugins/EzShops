package com.skyblockexp.ezshops.sellwand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SellWandUsageStoreTest {

    @TempDir
    Path dir;

    private SellWandUsageStore store() {
        return new SellWandUsageStore(new File(dir.toFile(), "usage.yml"), Logger.getAnonymousLogger());
    }

    @Test
    void consumeCountsDownAndRemovesExhaustedEntry() {
        final SellWandUsageStore store = store();
        final UUID id = UUID.randomUUID();
        store.register(id, 2);
        assertEquals(1, store.consume(id).getAsInt());
        assertEquals(0, store.consume(id).getAsInt());
        assertTrue(store.consume(id).isEmpty());
        assertTrue(store.remaining(id).isEmpty());
    }

    @Test
    void unknownIdIsRejected() {
        assertTrue(store().consume(UUID.randomUUID()).isEmpty());
    }

    @Test
    void unlimitedNeverRunsOut() {
        final SellWandUsageStore store = store();
        final UUID id = UUID.randomUUID();
        store.register(id, SellWandType.UNLIMITED);
        for (int i = 0; i < 5; i++) {
            assertEquals(SellWandType.UNLIMITED, store.consume(id).getAsInt());
        }
        store.refund(id);
        assertEquals(SellWandType.UNLIMITED, store.remaining(id).getAsInt());
    }

    @Test
    void refundRestoresAUseEvenAfterExhaustion() {
        final SellWandUsageStore store = store();
        final UUID id = UUID.randomUUID();
        store.register(id, 1);
        store.consume(id);
        store.refund(id);
        assertEquals(1, store.remaining(id).getAsInt());
    }

    @Test
    void persistsAcrossReload() {
        final SellWandUsageStore first = store();
        final UUID id = UUID.randomUUID();
        first.register(id, 7);
        first.consume(id);
        first.flush();

        final SellWandUsageStore second = store();
        second.load();
        assertEquals(6, second.remaining(id).getAsInt());
    }
}

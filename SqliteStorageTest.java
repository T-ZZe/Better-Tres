package fr.nightguard.storage;

import fr.nightguard.violations.Severity;
import fr.nightguard.violations.ViolationRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class SqliteStorageTest {

    @TempDir
    File dir;

    private static ViolationRecord record(UUID id, int n) {
        return new ViolationRecord(1000L + n, id, "Steve", "Fly", "test " + n, 1.0, n, Severity.MEDIUM, "action.none", 42);
    }

    @Test
    void storesAndReadsHistoryNewestFirst() {
        try (SqliteStorage storage = new SqliteStorage(new File(dir, "t.db"), 1000, Logger.getAnonymousLogger())) {
            UUID id = UUID.randomUUID();
            for (int i = 0; i < 5; i++) {
                storage.logViolation(record(id, i));
            }
            List<ViolationRecord> history = storage.history(id, 3).join();
            assertEquals(3, history.size());
            assertEquals("test 4", history.get(0).reason());
            assertEquals(42, history.get(0).ping());
            assertEquals(Severity.MEDIUM, history.get(0).severity());
        }
    }

    @Test
    void historyIsCappedPerPlayer() {
        try (SqliteStorage storage = new SqliteStorage(new File(dir, "cap.db"), 10, Logger.getAnonymousLogger())) {
            UUID id = UUID.randomUUID();
            UUID other = UUID.randomUUID();
            storage.logViolation(record(other, 0));
            for (int i = 0; i < 25; i++) {
                storage.logViolation(record(id, i));
            }
            List<ViolationRecord> history = storage.history(id, 100).join();
            assertEquals(10, history.size());
            assertEquals("test 24", history.get(0).reason());
            assertEquals(1, storage.history(other, 100).join().size(), "le plafond est propre à chaque joueur");
        }
    }

    @Test
    void clearHistoryOnlyAffectsOnePlayer() {
        try (SqliteStorage storage = new SqliteStorage(new File(dir, "clear.db"), 100, Logger.getAnonymousLogger())) {
            UUID a = UUID.randomUUID();
            UUID b = UUID.randomUUID();
            storage.logViolation(record(a, 1));
            storage.logViolation(record(b, 1));
            assertEquals(1, storage.clearHistory(a).join());
            assertTrue(storage.history(a, 10).join().isEmpty());
            assertEquals(1, storage.history(b, 10).join().size());
        }
    }

    @Test
    void eventsCanBeLoggedWithoutPersonalData() {
        try (SqliteStorage storage = new SqliteStorage(new File(dir, "ev.db"), 100, Logger.getAnonymousLogger())) {
            storage.logEvent(1L, UUID.randomUUID(), "Steve", "JOIN", null).join();
        }
    }
}

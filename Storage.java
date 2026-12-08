package fr.nightguard.storage;

import fr.nightguard.violations.ViolationRecord;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Abstraction du stockage. Toutes les opérations sont asynchrones (jamais sur le thread principal). */
public interface Storage extends AutoCloseable {

    CompletableFuture<Void> logViolation(ViolationRecord record);

    /** Événement technique : JOIN, QUIT, KICK, BAN, XRAY... Sans adresse IP. */
    CompletableFuture<Void> logEvent(long timestamp, UUID uuid, String player, String type, String details);

    CompletableFuture<List<ViolationRecord>> history(UUID uuid, int limit);

    CompletableFuture<Integer> clearHistory(UUID uuid);

    @Override
    void close();
}

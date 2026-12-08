package fr.nightguard.violations;

import java.util.UUID;

/** Entrée d'historique d'une détection. Ne contient aucune donnée personnelle superflue (pas d'IP). */
public record ViolationRecord(
        long timestamp,
        UUID uuid,
        String player,
        String check,
        String reason,
        double weight,
        double vl,
        Severity severity,
        String action,
        int ping) {
}

package fr.nightguard.violations;

/** Niveau de gravité d'une violation. */
public enum Severity {
    /** Comportement suspect : journalisation uniquement. */
    LOW,
    /** Plusieurs anomalies : alerte au staff. */
    MEDIUM,
    /** Preuves répétées : sanction automatique (si activée). */
    HIGH;

    public boolean atLeast(Severity other) {
        return this.ordinal() >= other.ordinal();
    }

    public static Severity parse(String raw, Severity fallback) {
        if (raw == null) {
            return fallback;
        }
        try {
            return valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}

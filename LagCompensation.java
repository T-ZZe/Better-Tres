package fr.nightguard.checks.movement;

/** Facteurs de tolérance liés au ping et aux TPS. Logique pure. */
public final class LagCompensation {

    private LagCompensation() {
    }

    /** Vrai si le serveur est trop lent pour juger les déplacements de façon fiable. */
    public static boolean serverLagging(double tps, double minTps) {
        return tps < minTps;
    }

    /** Multiplicateur (>= 1) appliqué aux vitesses horizontales autorisées. */
    public static double horizontalMultiplier(int pingMs, double tps) {
        double ping = Math.max(0, Math.min(pingMs, 1000));
        double tpsPenalty = tps < 19.5 ? (19.5 - Math.max(tps, 10)) * 0.02 : 0;
        return 1.0 + ping / 5000.0 + tpsPenalty;
    }

    /** Tolérance verticale (en blocs/tick) ajoutée à la trajectoire prédite. */
    public static double verticalTolerance(double base, int pingMs, double tps) {
        double ping = Math.max(0, Math.min(pingMs, 1000));
        double tpsPenalty = tps < 19.5 ? (19.5 - Math.max(tps, 10)) * 0.004 : 0;
        return base + ping / 20000.0 + tpsPenalty;
    }
}

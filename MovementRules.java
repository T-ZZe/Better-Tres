package fr.nightguard.checks.movement;

/**
 * Règles de mouvement basées sur la physique de Minecraft Java. Logique pure, sans dépendance
 * Bukkit, pour pouvoir être testée contre des trajectoires légitimes (anti faux positifs).
 */
public final class MovementRules {

    /** Vitesse verticale initiale d'un saut (blocs/tick). */
    public static final double JUMP_VELOCITY = 0.42;
    private static final double GRAVITY = 0.08;
    private static final double DRAG = 0.98;

    /** Vitesse de marche par défaut d'un joueur dans Bukkit. */
    public static final double DEFAULT_WALK_SPEED = 0.2;

    private MovementRules() {
    }

    /** Déplacement vertical attendu au tick suivant en chute libre ou en saut. */
    public static double expectedDy(double lastDy) {
        return (lastDy - GRAVITY) * DRAG;
    }

    /**
     * Vrai si le joueur monte ou tombe trop lentement par rapport à la physique vanilla
     * (couvre le vol stationnaire, la montée libre et la chute ralentie).
     */
    public static boolean exceedsPrediction(double dy, double lastDy, double tolerance) {
        return dy > expectedDy(lastDy) + tolerance;
    }

    /** Déplacement vertical maximal du premier tick de saut. {@code jumpBoostAmplifier} = -1 si aucun effet. */
    public static double maxJumpDy(int jumpBoostAmplifier) {
        double boost = jumpBoostAmplifier >= 0 ? 0.1 * (jumpBoostAmplifier + 1) : 0;
        return JUMP_VELOCITY + boost;
    }

    public static boolean illegalFirstAscent(double dy, int jumpBoostAmplifier, double tolerance) {
        return dy > maxJumpDy(jumpBoostAmplifier) + tolerance;
    }

    /**
     * Vitesse horizontale maximale par tick, avec une marge volontairement généreuse (saut en sprint
     * inclus).
     *
     * @param walkSpeed        valeur de {@code Player#getWalkSpeed()}
     * @param speedAmplifier   amplificateur de l'effet Vitesse, -1 si aucun
     * @param baseMax          vitesse max de référence pour walkSpeed = 0.2 (config)
     * @param onIce            vrai si le joueur est sur de la glace
     * @param soulSpeedBlock   vrai si le joueur est sur du sable/sol des âmes
     */
    public static double maxHorizontal(double walkSpeed, int speedAmplifier, double baseMax,
                                       boolean onIce, boolean soulSpeedBlock) {
        double max = baseMax * (walkSpeed / DEFAULT_WALK_SPEED);
        if (speedAmplifier >= 0) {
            max *= 1.0 + 0.2 * (speedAmplifier + 1);
        }
        if (onIce) {
            max *= 2.0;
        }
        if (soulSpeedBlock) {
            max *= 2.0;
        }
        return max;
    }
}

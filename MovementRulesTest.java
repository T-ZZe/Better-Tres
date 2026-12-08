package fr.nightguard.checks;

import fr.nightguard.checks.movement.LagCompensation;
import fr.nightguard.checks.movement.MovementRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MovementRulesTest {

    private static final double TOL = 0.03;

    /** Trajectoire d'un saut vanilla : aucun tick ne doit être jugé anormal (anti faux positif). */
    @Test
    void vanillaJumpTrajectoryIsNeverFlagged() {
        double vy = MovementRules.JUMP_VELOCITY;
        double lastDy = 0;
        for (int airTick = 1; airTick <= 40; airTick++) {
            double dy = vy; // déplacement observé au tick
            if (airTick == 1) {
                assertFalse(MovementRules.illegalFirstAscent(dy, -1, TOL + 0.05), "premier tick du saut");
            } else if (airTick >= 3) {
                assertFalse(MovementRules.exceedsPrediction(dy, lastDy, TOL), "tick " + airTick);
            }
            lastDy = dy;
            vy = (vy - 0.08) * 0.98;
        }
    }

    @Test
    void vanillaFreeFallIsNeverFlagged() {
        double vy = -0.0784;
        double lastDy = 0;
        for (int t = 1; t <= 60; t++) {
            double dy = vy;
            if (t >= 3) {
                assertFalse(MovementRules.exceedsPrediction(dy, lastDy, TOL), "tick " + t);
            }
            lastDy = dy;
            vy = (vy - 0.08) * 0.98;
        }
    }

    @Test
    void hoveringIsFlagged() {
        // dy = 0 alors que la gravité devrait faire chuter le joueur
        double lastDy = -0.2;
        assertTrue(MovementRules.exceedsPrediction(0.0, lastDy, TOL));
    }

    @Test
    void slowFallIsFlagged() {
        double lastDy = -0.5;
        assertTrue(MovementRules.exceedsPrediction(-0.05, lastDy, TOL));
    }

    @Test
    void headBumpDoesNotTriggerPrediction() {
        // Après un plafond le joueur redescend plus vite que prévu : jamais anormal.
        assertFalse(MovementRules.exceedsPrediction(-0.0784, 0.1, TOL));
    }

    @Test
    void jumpBoostRaisesAllowedFirstAscent() {
        double boosted = MovementRules.maxJumpDy(1);
        assertTrue(boosted > MovementRules.maxJumpDy(-1));
        assertFalse(MovementRules.illegalFirstAscent(boosted, 1, TOL));
        assertTrue(MovementRules.illegalFirstAscent(boosted, -1, TOL));
        assertTrue(MovementRules.illegalFirstAscent(1.0, -1, TOL));
    }

    @Test
    void normalSprintJumpSpeedIsBelowTheLimit() {
        // Un saut en sprint dépasse rarement 0,36 b/tick sur sol normal.
        double limit = MovementRules.maxHorizontal(0.2, -1, 0.42, false, false);
        assertTrue(0.36 < limit);
        assertTrue(0.8 > limit, "un speed hack à 0.8 b/tick doit dépasser la limite");
    }

    @Test
    void speedEffectIceAndSoulSpeedRaiseTheLimit() {
        double base = MovementRules.maxHorizontal(0.2, -1, 0.42, false, false);
        assertTrue(MovementRules.maxHorizontal(0.2, 1, 0.42, false, false) > base);
        assertEquals(base * 2, MovementRules.maxHorizontal(0.2, -1, 0.42, true, false), 1e-9);
        assertEquals(base * 2, MovementRules.maxHorizontal(0.2, -1, 0.42, false, true), 1e-9);
    }

    @Test
    void walkSpeedScalesTheLimit() {
        double normal = MovementRules.maxHorizontal(0.2, -1, 0.42, false, false);
        assertEquals(normal * 2, MovementRules.maxHorizontal(0.4, -1, 0.42, false, false), 1e-9);
    }

    @Test
    void lagCompensationIsMonotonic() {
        assertEquals(1.0, LagCompensation.horizontalMultiplier(0, 20), 1e-9);
        assertTrue(LagCompensation.horizontalMultiplier(300, 20) > LagCompensation.horizontalMultiplier(20, 20));
        assertTrue(LagCompensation.horizontalMultiplier(50, 15) > LagCompensation.horizontalMultiplier(50, 20));
        assertTrue(LagCompensation.verticalTolerance(0.03, 400, 20) > 0.03);
        assertTrue(LagCompensation.serverLagging(12, 17));
        assertFalse(LagCompensation.serverLagging(19.9, 17));
    }
}

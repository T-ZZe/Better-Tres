package fr.nightguard.violations;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ViolationManagerTest {

    private static final long MIN = 60_000L;

    private static ViolationSettings enforce(boolean ban) {
        return new ViolationSettings(5, 15, 50, 20, 0.5, true, ban, true, 0.5, false, false);
    }

    @Test
    void severityFollowsThresholds() {
        ViolationManager m = new ViolationManager(enforce(false));
        UUID id = UUID.randomUUID();
        ViolationResult r = null;
        for (int i = 0; i < 4; i++) {
            r = m.flag(id, "Fly", 1, 0);
        }
        assertEquals(Severity.LOW, r.severity());
        r = m.flag(id, "Fly", 1, 0);
        assertEquals(Severity.MEDIUM, r.severity());
        assertEquals(Action.NONE, r.action());
    }

    @Test
    void kickHappensAtKickThresholdAndVlIsLowered() {
        ViolationManager m = new ViolationManager(enforce(false));
        UUID id = UUID.randomUUID();
        ViolationResult r = null;
        for (int i = 0; i < 15; i++) {
            r = m.flag(id, "Fly", 1, 0);
        }
        assertEquals(Severity.HIGH, r.severity());
        assertEquals(Action.KICK, r.action());
        assertEquals(7.5, r.vl(), 1e-9);
        assertEquals(1, m.totalKicks());
    }

    @Test
    void singleDetectionNeverSanctions() {
        ViolationManager m = new ViolationManager(enforce(true));
        ViolationResult r = m.flag(UUID.randomUUID(), "Speed", 1, 0);
        assertEquals(Action.NONE, r.action());
        assertEquals(Action.NONE, r.wouldBe());
    }

    @Test
    void even_a_huge_single_weight_never_bans_without_prior_kick() {
        ViolationManager m = new ViolationManager(enforce(true));
        ViolationResult r = m.flag(UUID.randomUUID(), "Fly", 1000, 0);
        assertNotEquals(Action.BAN, r.action());
        assertEquals(Action.KICK, r.action());
    }

    @Test
    void banRequiresPriorKickEnoughFlagsAndPoints() {
        ViolationManager m = new ViolationManager(enforce(true));
        UUID id = UUID.randomUUID();
        boolean banned = false;
        int kicks = 0;
        for (int i = 0; i < 200 && !banned; i++) {
            ViolationResult r = m.flag(id, "Fly", 1, 0);
            if (r.action() == Action.KICK) {
                kicks++;
            }
            if (r.action() == Action.BAN) {
                banned = true;
                assertTrue(kicks >= 1, "un ban exige au moins un kick préalable");
                assertTrue(r.totalFlags() >= 20);
            }
        }
        assertTrue(banned, "un cheater persistant finit par être banni");
    }

    @Test
    void automaticBanDisabledNeverBans() {
        ViolationManager m = new ViolationManager(enforce(false));
        UUID id = UUID.randomUUID();
        for (int i = 0; i < 500; i++) {
            assertNotEquals(Action.BAN, m.flag(id, "Fly", 1, 0).action());
        }
        assertEquals(0, m.totalBans());
    }

    @Test
    void testModeNeverSanctionsButReportsWhatWouldHappen() {
        ViolationSettings s = new ViolationSettings(5, 15, 50, 20, 0.5, true, false, true, 0.5, true, false);
        ViolationManager m = new ViolationManager(s);
        UUID id = UUID.randomUUID();
        ViolationResult r = null;
        for (int i = 0; i < 15; i++) {
            r = m.flag(id, "Fly", 1, 0);
        }
        assertEquals(Action.NONE, r.action());
        assertEquals(Action.KICK, r.wouldBe());
        assertEquals(0, m.totalKicks());
    }

    @Test
    void alertOnlyModeNeverSanctions() {
        ViolationSettings s = new ViolationSettings(5, 15, 50, 20, 0.5, true, true, true, 0.5, false, true);
        ViolationManager m = new ViolationManager(s);
        UUID id = UUID.randomUUID();
        for (int i = 0; i < 300; i++) {
            assertEquals(Action.NONE, m.flag(id, "Fly", 1, 0).action());
        }
    }

    @Test
    void automaticKickDisabledNeverKicks() {
        ViolationSettings s = new ViolationSettings(5, 15, 50, 20, 0.5, false, false, true, 0.5, false, false);
        ViolationManager m = new ViolationManager(s);
        UUID id = UUID.randomUUID();
        for (int i = 0; i < 100; i++) {
            assertEquals(Action.NONE, m.flag(id, "Fly", 1, 0).action());
        }
    }

    @Test
    void violationsDecayOverTime() {
        ViolationManager m = new ViolationManager(enforce(false));
        UUID id = UUID.randomUUID();
        for (int i = 0; i < 10; i++) {
            m.flag(id, "Fly", 1, 0);
        }
        assertEquals(10, m.vl(id, "Fly", 0), 1e-9);
        assertEquals(8, m.vl(id, "Fly", 4 * MIN), 1e-9);
        assertEquals(0, m.vl(id, "Fly", 60 * MIN), 1e-9);
    }

    @Test
    void decayCanBeDisabled() {
        ViolationSettings s = new ViolationSettings(5, 15, 50, 20, 0.5, true, false, false, 0.5, false, false);
        ViolationManager m = new ViolationManager(s);
        UUID id = UUID.randomUUID();
        m.flag(id, "Fly", 3, 0);
        assertEquals(3, m.vl(id, "Fly", 600 * MIN), 1e-9);
    }

    @Test
    void checksAreIndependent() {
        ViolationManager m = new ViolationManager(enforce(false));
        UUID id = UUID.randomUUID();
        for (int i = 0; i < 14; i++) {
            m.flag(id, "Fly", 1, 0);
        }
        ViolationResult speed = m.flag(id, "Speed", 1, 0);
        assertEquals(Severity.LOW, speed.severity());
        assertEquals(2, m.snapshot(id, 0).size());
    }

    @Test
    void resetAndPurgeFreeMemory() {
        ViolationManager m = new ViolationManager(enforce(false));
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        m.flag(a, "Fly", 1, 0);
        m.flag(b, "Fly", 1, 9 * MIN);
        assertEquals(2, m.trackedPlayers());
        assertEquals(1, m.purgeStale(11 * MIN, 10 * MIN));
        assertEquals(1, m.trackedPlayers());
        m.reset(b);
        assertEquals(0, m.trackedPlayers());
    }

    @Test
    void settingsValidationRejectsIncoherentThresholds() {
        assertTrue(ViolationSettings.defaults().validate().isEmpty());
        assertFalse(new ViolationSettings(10, 5, 50, 20, 0.5, true, false, true, 0.5, true, false).validate().isEmpty());
        assertFalse(new ViolationSettings(5, 15, 10, 20, 0.5, true, false, true, 0.5, true, false).validate().isEmpty());
        assertFalse(new ViolationSettings(5, 15, 50, 20, 1.5, true, false, true, 0.5, true, false).validate().isEmpty());
    }
}

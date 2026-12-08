package fr.nightguard.violations;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Cœur du système de violations. Logique pure (aucune dépendance Bukkit) : le temps est fourni par
 * l'appelant, ce qui rend le comportement entièrement testable.
 *
 * <p>Principes : un VL est propre à un couple (joueur, check) ; il décroît avec le temps ; un kick
 * ramène le VL à une fraction du seuil ; un ban n'est possible qu'après au moins un kick, un
 * nombre minimal de détections et un cumul de points élevé : jamais sur une détection isolée.
 */
public final class ViolationManager {

    private static final class CheckState {
        double vl;
        double points;
        int flags;
        int kicks;
        long lastUpdate;
    }

    private static final class PlayerState {
        final Map<String, CheckState> checks = new LinkedHashMap<>();
        long lastTouch;
    }

    private final Map<UUID, PlayerState> players = new ConcurrentHashMap<>();
    private volatile ViolationSettings settings;

    private final AtomicLong totalFlags = new AtomicLong();
    private final AtomicLong totalKicks = new AtomicLong();
    private final AtomicLong totalBans = new AtomicLong();

    public ViolationManager(ViolationSettings settings) {
        this.settings = settings;
    }

    public void updateSettings(ViolationSettings settings) {
        this.settings = settings;
    }

    public ViolationSettings settings() {
        return settings;
    }

    public ViolationResult flag(UUID id, String check, double weight, long now) {
        ViolationSettings s = this.settings;
        PlayerState player = players.computeIfAbsent(id, k -> new PlayerState());
        synchronized (player) {
            CheckState state = player.checks.computeIfAbsent(check, k -> {
                CheckState created = new CheckState();
                created.lastUpdate = now;
                return created;
            });
            decay(state, now, s);
            state.vl += weight;
            state.points += weight;
            state.flags++;
            state.lastUpdate = now;
            player.lastTouch = now;
            totalFlags.incrementAndGet();

            Severity severity = severityFor(state.vl, s);
            Action wouldBe = Action.NONE;
            if (severity == Severity.HIGH) {
                if (s.automaticBan() && state.kicks >= 1
                        && state.points >= s.banThreshold() && state.flags >= s.minFlagsForBan()) {
                    wouldBe = Action.BAN;
                } else if (s.automaticKick()) {
                    wouldBe = Action.KICK;
                }
            }

            boolean sanctionsEnabled = !s.testMode() && !s.alertOnly();
            Action effective = sanctionsEnabled ? wouldBe : Action.NONE;

            // Le VL est abaissé aussi en mode test, pour que le journal ne se répète pas à chaque flag.
            if (wouldBe == Action.KICK) {
                state.vl = s.kickThreshold() * s.kickResetRatio();
                if (sanctionsEnabled) {
                    state.kicks++;
                    totalKicks.incrementAndGet();
                }
            } else if (wouldBe == Action.BAN) {
                state.vl = 0;
                if (sanctionsEnabled) {
                    totalBans.incrementAndGet();
                }
            }
            return new ViolationResult(check, state.vl, severity, effective, wouldBe, state.flags);
        }
    }

    /** VL courant (décroissance appliquée) pour un check. */
    public double vl(UUID id, String check, long now) {
        PlayerState player = players.get(id);
        if (player == null) {
            return 0;
        }
        synchronized (player) {
            CheckState state = player.checks.get(check);
            if (state == null) {
                return 0;
            }
            decay(state, now, settings);
            return state.vl;
        }
    }

    /** Copie des VL non nuls d'un joueur, décroissance appliquée. */
    public Map<String, Double> snapshot(UUID id, long now) {
        Map<String, Double> out = new LinkedHashMap<>();
        PlayerState player = players.get(id);
        if (player == null) {
            return out;
        }
        synchronized (player) {
            for (Map.Entry<String, CheckState> e : player.checks.entrySet()) {
                decay(e.getValue(), now, settings);
                if (e.getValue().vl > 0.0001) {
                    out.put(e.getKey(), e.getValue().vl);
                }
            }
        }
        return out;
    }

    public void reset(UUID id) {
        players.remove(id);
    }

    /** Supprime les joueurs sans activité depuis {@code maxAgeMs} : évite toute fuite mémoire. */
    public int purgeStale(long now, long maxAgeMs) {
        int removed = 0;
        for (Map.Entry<UUID, PlayerState> e : players.entrySet()) {
            boolean stale;
            synchronized (e.getValue()) {
                stale = now - e.getValue().lastTouch > maxAgeMs;
            }
            if (stale && players.remove(e.getKey(), e.getValue())) {
                removed++;
            }
        }
        return removed;
    }

    public int trackedPlayers() {
        return players.size();
    }

    public long totalFlags() {
        return totalFlags.get();
    }

    public long totalKicks() {
        return totalKicks.get();
    }

    public long totalBans() {
        return totalBans.get();
    }

    private static Severity severityFor(double vl, ViolationSettings s) {
        if (vl >= s.kickThreshold()) {
            return Severity.HIGH;
        }
        if (vl >= s.warningThreshold()) {
            return Severity.MEDIUM;
        }
        return Severity.LOW;
    }

    private static void decay(CheckState state, long now, ViolationSettings s) {
        if (!s.decayEnabled() || now <= state.lastUpdate) {
            return;
        }
        double minutes = (now - state.lastUpdate) / 60_000.0;
        double amount = minutes * s.decayPerMinute();
        state.vl = Math.max(0, state.vl - amount);
        state.points = Math.max(0, state.points - amount);
        state.lastUpdate = now;
    }
}

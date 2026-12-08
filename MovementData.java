package fr.nightguard.checks.movement;

import org.bukkit.World;

/** État de mouvement d'un joueur. Accédé uniquement depuis le thread principal. */
public final class MovementData {

    public World world;
    public boolean initialized;
    public double lastDy;
    public int airTicks;
    public long lastMoveMs;
    public long graceUntilMs;
    public double flyBuffer;
    public double speedBuffer;

    public void reset(World world, long now) {
        this.world = world;
        this.initialized = true;
        this.lastDy = 0;
        this.airTicks = 0;
        this.lastMoveMs = now;
        this.flyBuffer = 0;
        this.speedBuffer = 0;
    }

    /** Étend la période de grâce jusqu'à au moins {@code now + durationMs}. */
    public void grace(long now, long durationMs) {
        this.graceUntilMs = Math.max(this.graceUntilMs, now + durationMs);
    }

    public boolean inGrace(long now) {
        return now < graceUntilMs;
    }
}

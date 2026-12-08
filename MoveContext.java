package fr.nightguard.checks.movement;

import org.bukkit.Location;
import org.bukkit.entity.Player;

/** Données d'un déplacement, calculées une seule fois et partagées entre les checks. */
public final class MoveContext {

    public final Player player;
    public final MovementData data;
    public final Location from;
    public final Location to;
    public final double dx;
    public final double dy;
    public final double dz;
    public final double horizontal;
    /** Nombre de ticks écoulés depuis le dernier paquet de mouvement (>= 1). */
    public final double ticks;
    public final int ping;
    public final double tps;
    public final boolean onGround;
    private Surroundings surroundings;

    public MoveContext(Player player, MovementData data, Location from, Location to,
                       double ticks, int ping, double tps, boolean onGround) {
        this.player = player;
        this.data = data;
        this.from = from;
        this.to = to;
        this.dx = to.getX() - from.getX();
        this.dy = to.getY() - from.getY();
        this.dz = to.getZ() - from.getZ();
        this.horizontal = Math.sqrt(dx * dx + dz * dz);
        this.ticks = ticks;
        this.ping = ping;
        this.tps = tps;
        this.onGround = onGround;
    }

    /** Analyse des blocs environnants, calculée à la demande (coûteuse) puis mise en cache. */
    public Surroundings surroundings() {
        if (surroundings == null) {
            surroundings = Surroundings.scan(player, to);
        }
        return surroundings;
    }
}

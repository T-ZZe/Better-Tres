package fr.nightguard.checks.movement;

import fr.nightguard.NightGuard;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerRiptideEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.event.vehicle.VehicleExitEvent;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Écoute les déplacements, maintient l'état de chaque joueur et distribue le contexte aux checks
 * de mouvement. Gère aussi toutes les périodes de grâce (téléportation, knockback, élytres...).
 */
public final class MovementTracker implements Listener {

    private final NightGuard plugin;
    private final FlyCheck fly;
    private final SpeedCheck speed;
    private final Map<UUID, MovementData> data = new ConcurrentHashMap<>();
    /** Staff (clé) qui observe les métriques de mouvement d'un joueur (valeur) via /ng debug. */
    private final Map<UUID, UUID> debugWatchers = new ConcurrentHashMap<>();

    public MovementTracker(NightGuard plugin, FlyCheck fly, SpeedCheck speed) {
        this.plugin = plugin;
        this.fly = fly;
        this.speed = speed;
    }

    public boolean toggleDebug(UUID staff, UUID target) {
        if (target.equals(debugWatchers.get(staff))) {
            debugWatchers.remove(staff);
            return false;
        }
        debugWatchers.put(staff, target);
        return true;
    }

    public int trackedPlayers() {
        return data.size();
    }

    // ------------------------------------------------------------------ déplacement

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedPosition()) {
            return;
        }
        Player player = event.getPlayer();
        Location from = event.getFrom();
        Location to = event.getTo();
        long now = System.currentTimeMillis();

        MovementData d = data.computeIfAbsent(player.getUniqueId(), k -> new MovementData());
        if (!d.initialized || d.world != to.getWorld()) {
            d.reset(to.getWorld(), now);
            return;
        }

        boolean wantFly = fly.isEnabled();
        boolean wantSpeed = speed.isEnabled();
        boolean exempt = plugin.exemptions().isExempt(player) || stateExempt(player);
        if (exempt) {
            d.grace(now, plugin.settings().graceFlightMs);
        }

        double ticks = Math.max(1.0, (now - d.lastMoveMs) / 50.0);
        boolean onGround = Surroundings.serverOnGround(to);
        double dy = to.getY() - from.getY();

        boolean checking = !exempt && (wantFly || wantSpeed) && !d.inGrace(now);
        double tps = currentTps();
        if (checking && !LagCompensation.serverLagging(tps, plugin.settings().minTps)) {
            MoveContext ctx = new MoveContext(player, d, from, to, ticks, safePing(player), tps, onGround);
            d.airTicks = onGround ? 0 : d.airTicks + 1;
            try {
                if (wantFly) {
                    fly.onMove(ctx);
                }
                if (wantSpeed) {
                    speed.onMove(ctx);
                }
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Erreur dans un check de mouvement : " + e);
            }
            sendDebug(player, d, ctx);
        } else {
            // Pendant une exemption ou une grâce on suit l'état sans juger, puis on repart d'une base saine.
            d.airTicks = 0;
            d.flyBuffer = 0;
            d.speedBuffer = 0;
        }
        d.lastDy = dy;
        d.lastMoveMs = now;
    }

    private static boolean stateExempt(Player p) {
        GameMode mode = p.getGameMode();
        return mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR
                || p.getAllowFlight() || p.isFlying() || p.isGliding() || p.isRiptiding()
                || p.isInsideVehicle() || p.isDead();
    }

    private void sendDebug(Player target, MovementData d, MoveContext ctx) {
        if (debugWatchers.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, UUID> e : debugWatchers.entrySet()) {
            if (!e.getValue().equals(target.getUniqueId())) {
                continue;
            }
            Player staff = Bukkit.getPlayer(e.getKey());
            if (staff == null) {
                debugWatchers.remove(e.getKey());
                continue;
            }
            staff.sendActionBar(Component.text(String.format(Locale.ROOT,
                    "%s h=%.3f dy=%.3f air=%d sol=%s buf(f/s)=%.1f/%.1f ping=%d",
                    target.getName(), ctx.horizontal / ctx.ticks, ctx.dy, d.airTicks, ctx.onGround,
                    d.flyBuffer, d.speedBuffer, ctx.ping)));
        }
    }

    // ------------------------------------------------------------------ périodes de grâce

    private void grace(Player player, long durationMs) {
        data.computeIfAbsent(player.getUniqueId(), k -> new MovementData()).grace(System.currentTimeMillis(), durationMs);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTeleport(PlayerTeleportEvent event) {
        grace(event.getPlayer(), plugin.settings().graceTeleportMs);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        MovementData d = data.get(event.getPlayer().getUniqueId());
        if (d != null) {
            d.initialized = false;
        }
        grace(event.getPlayer(), plugin.settings().graceTeleportMs);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        MovementData d = data.get(event.getPlayer().getUniqueId());
        if (d != null) {
            d.initialized = false;
        }
        grace(event.getPlayer(), plugin.settings().graceTeleportMs);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onVelocity(PlayerVelocityEvent event) {
        grace(event.getPlayer(), plugin.settings().graceVelocityMs);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) {
            grace(player, plugin.settings().graceVelocityMs);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onExplosion(EntityExplodeEvent event) {
        // Explosions (TNT, creeper, charge de vent) : projection des joueurs proches.
        double radius = event.getEntityType() == EntityType.WIND_CHARGE
                || event.getEntityType() == EntityType.BREEZE_WIND_CHARGE ? 8 : 16;
        for (Player p : event.getLocation().getNearbyPlayers(radius)) {
            grace(p, plugin.settings().graceVelocityMs * 2);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onGlide(EntityToggleGlideEvent event) {
        if (event.getEntity() instanceof Player player) {
            grace(player, plugin.settings().graceElytraMs);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRiptide(PlayerRiptideEvent event) {
        grace(event.getPlayer(), plugin.settings().graceRiptideMs);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onVehicleExit(VehicleExitEvent event) {
        if (event.getExited() instanceof Player player) {
            grace(player, plugin.settings().graceTeleportMs);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onGameMode(PlayerGameModeChangeEvent event) {
        grace(event.getPlayer(), plugin.settings().graceFlightMs);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onToggleFlight(PlayerToggleFlightEvent event) {
        grace(event.getPlayer(), plugin.settings().graceFlightMs);
    }

    // ------------------------------------------------------------------ nettoyage

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        data.remove(id);
        debugWatchers.remove(id);
        debugWatchers.values().removeIf(id::equals);
    }

    private static double currentTps() {
        try {
            return Math.min(20.0, Bukkit.getTPS()[0]);
        } catch (Throwable t) {
            return 20.0;
        }
    }

    private static int safePing(Player player) {
        try {
            return player.getPing();
        } catch (Throwable t) {
            return 0;
        }
    }
}

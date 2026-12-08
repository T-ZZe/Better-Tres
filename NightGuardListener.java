package fr.nightguard;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Connexions : journalisation, rappel Anti-Xray au staff et nettoyage des données volatiles. */
public final class NightGuardListener implements Listener {

    private final NightGuard plugin;

    public NightGuardListener(NightGuard plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.storage().logEvent(System.currentTimeMillis(), player.getUniqueId(), player.getName(), "JOIN", null);
        if (player.hasPermission("nightguard.alerts")) {
            // Légère attente pour que le message ne se perde pas dans le flux de connexion.
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    plugin.xray().remindStaff(player);
                }
            }, 60L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        plugin.storage().logEvent(System.currentTimeMillis(), player.getUniqueId(), player.getName(), "QUIT", null);
        plugin.alerts().forget(player.getUniqueId());
        plugin.exemptions().forget(player.getUniqueId());
        // Les VL ne sont volontairement pas supprimés ici : ils décroissent puis sont purgés (anti-reconnexion).
    }
}

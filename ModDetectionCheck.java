package fr.nightguard.checks.mods;

import fr.nightguard.NightGuard;
import fr.nightguard.checks.Check;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Détecte les mods interdits grâce aux canaux de plugin que le client enregistre et à sa marque.
 *
 * <p>Limites importantes : seuls les mods qui communiquent avec le serveur sont visibles. Freecam, ESP et
 * la plupart des Xray en mod client n'utilisent aucun canal et sont indétectables par cette méthode. Un
 * client modifié peut aussi falsifier ces informations. Seule une correspondance positive avec un mod
 * interdit est exploitée ; l'absence d'information n'est jamais un motif de sanction.
 */
public final class ModDetectionCheck extends Check implements Listener {

    private final ModRegistry registry;
    private final Set<UUID> reported = ConcurrentHashMap.newKeySet();

    public ModDetectionCheck(NightGuard plugin, ModRegistry registry) {
        super(plugin, "ModDetection");
        this.registry = registry;
    }

    @Override
    public boolean isEnabled() {
        return plugin.settings().modDetectionEnabled;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        long delay = plugin.settings().modCheckDelayTicks;
        // Marque et canaux arrivent peu après la connexion : deux vérifications espacées.
        Bukkit.getScheduler().runTaskLater(plugin, () -> scan(player), delay);
        Bukkit.getScheduler().runTaskLater(plugin, () -> scan(player), delay + 100L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRegister(PlayerRegisterChannelEvent event) {
        Player player = event.getPlayer();
        if (!active(player)) {
            return;
        }
        List<ModEntry> hits = registry.match(List.of(event.getChannel()), null);
        if (!hits.isEmpty()) {
            detect(player, hits, "canal " + event.getChannel());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        reported.remove(event.getPlayer().getUniqueId());
    }

    private boolean active(Player player) {
        return isEnabled() && player.isOnline() && !reported.contains(player.getUniqueId())
                && !plugin.exemptions().isModExempt(player);
    }

    private void scan(Player player) {
        if (!active(player)) {
            return;
        }
        try {
            Set<String> channels = player.getListeningPluginChannels();
            String brand = player.getClientBrandName();
            List<ModEntry> hits = registry.match(channels, brand);
            if (!hits.isEmpty()) {
                detect(player, hits, brand == null ? "canaux du client" : "marque « " + brand + " » / canaux du client");
            }
        } catch (RuntimeException e) {
            plugin.getLogger().warning("Erreur lors de la détection de mods : " + e);
        }
    }

    private void detect(Player player, List<ModEntry> hits, String evidence) {
        if (!reported.add(player.getUniqueId())) {
            return;
        }
        List<String> names = new ArrayList<>();
        for (ModEntry e : hits) {
            names.add(e.name());
        }
        plugin.punishments().handleModDetection(player, names, evidence);
    }
}

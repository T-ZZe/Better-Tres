package fr.nightguard.notifications;

import fr.nightguard.NightGuard;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Envoi des alertes et notifications aux membres du staff autorisés (permission nightguard.alerts). */
public final class AlertService {

    private static final String PERMISSION = "nightguard.alerts";

    private final NightGuard plugin;
    private final Set<UUID> alertsOff = ConcurrentHashMap.newKeySet();
    private final Set<UUID> notificationsOff = ConcurrentHashMap.newKeySet();

    public AlertService(NightGuard plugin) {
        this.plugin = plugin;
    }

    /** Bascule les alertes de détection pour un membre du staff. Retourne true si elles sont activées. */
    public boolean toggleAlerts(UUID uuid) {
        return toggle(alertsOff, uuid);
    }

    /** Bascule les notifications système (ex. avertissement Anti-Xray). Retourne true si activées. */
    public boolean toggleNotifications(UUID uuid) {
        return toggle(notificationsOff, uuid);
    }

    private static boolean toggle(Set<UUID> offSet, UUID uuid) {
        if (offSet.remove(uuid)) {
            return true;
        }
        offSet.add(uuid);
        return false;
    }

    public void forget(UUID uuid) {
        alertsOff.remove(uuid);
        notificationsOff.remove(uuid);
    }

    /** Alerte de détection : lignes multiples au format du fichier de langue. */
    public void sendDetectionAlert(Map<String, String> placeholders) {
        if (!plugin.settings().alerts) {
            return;
        }
        List<Component> lines = plugin.messages().getList("alert.format", placeholders);
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission(PERMISSION) && !alertsOff.contains(staff.getUniqueId())) {
                lines.forEach(staff::sendMessage);
            }
        }
    }

    /** Notification système à destination du staff (ignorée si general.notifications = false). */
    public void sendNotification(String messageKey, Map<String, String> placeholders) {
        if (!plugin.settings().notifications) {
            return;
        }
        Component message = plugin.messages().get(messageKey, placeholders);
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission(PERMISSION) && !notificationsOff.contains(staff.getUniqueId())) {
                staff.sendMessage(message);
            }
        }
    }

    public void sendNotificationTo(Player staff, String messageKey, Map<String, String> placeholders) {
        if (plugin.settings().notifications && !notificationsOff.contains(staff.getUniqueId())) {
            staff.sendMessage(plugin.messages().get(messageKey, placeholders));
        }
    }
}

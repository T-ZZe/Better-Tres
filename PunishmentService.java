package fr.nightguard.punishments;

import fr.nightguard.NightGuard;
import fr.nightguard.violations.Action;
import fr.nightguard.violations.ViolationRecord;
import fr.nightguard.violations.ViolationResult;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Applique le résultat d'une détection : journalisation, alerte, sanction. À appeler depuis le
 * thread principal (les checks s'exécutent dans les événements Bukkit).
 */
public final class PunishmentService {

    private final NightGuard plugin;

    public PunishmentService(NightGuard plugin) {
        this.plugin = plugin;
    }

    public void handle(Player player, String reason, double weight, ViolationResult result) {
        long now = System.currentTimeMillis();
        int ping = safePing(player);

        String actionLabel = actionLabel(result);
        plugin.storage().logViolation(new ViolationRecord(now, player.getUniqueId(), player.getName(),
                result.check(), reason, weight, result.vl(), result.severity(), actionLabel, ping));

        Map<String, String> ph = new LinkedHashMap<>();
        ph.put("player", player.getName());
        ph.put("check", result.check());
        ph.put("vl", String.format(java.util.Locale.ROOT, "%.1f", result.vl()));
        ph.put("ping", String.valueOf(ping));
        ph.put("action", plugin.messages().raw(actionLabel));
        ph.put("reason", reason);
        ph.put("severity", result.severity().name());

        if (plugin.settings().logToConsole && result.severity().atLeast(plugin.settings().alertMinSeverity)) {
            plugin.getLogger().info(plugin.messages().plain("console.flag", ph));
        }
        if (result.severity().atLeast(plugin.settings().alertMinSeverity)) {
            plugin.alerts().sendDetectionAlert(ph);
        }

        switch (result.action()) {
            case KICK -> {
                plugin.storage().logEvent(now, player.getUniqueId(), player.getName(), "KICK",
                        result.check() + " vl=" + ph.get("vl"));
                player.kick(plugin.messages().get("kick.message", ph));
            }
            case BAN -> {
                plugin.storage().logEvent(now, player.getUniqueId(), player.getName(), "BAN",
                        result.check() + " vl=" + ph.get("vl"));
                String command = plugin.settings().banCommand.replace("{player}", player.getName());
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
                if (player.isOnline()) {
                    player.kick(plugin.messages().get("kick.message", ph));
                }
            }
            case NONE -> { }
        }
    }

    /**
     * Mod interdit détecté (correspondance positive). Respecte le mode test, le mode alerte seule et
     * automatic-kick, comme les autres sanctions.
     */
    public void handleModDetection(Player player, java.util.List<String> modNames, String evidence) {
        var settings = plugin.settings();
        var vs = settings.violations;
        boolean wouldKick = vs.automaticKick() && settings.modKickOnDetect;
        boolean kick = wouldKick && !vs.testMode() && !vs.alertOnly();
        String actionLabel = kick ? "action.kick" : wouldKick ? "action.test-kick" : "action.none";
        long now = System.currentTimeMillis();
        int ping = safePing(player);
        String mods = String.join(", ", modNames);
        String reason = "Mod interdit : " + mods + " (" + evidence + ")";

        plugin.storage().logViolation(new ViolationRecord(now, player.getUniqueId(), player.getName(),
                "ModDetection", reason, 0, 0, fr.nightguard.violations.Severity.HIGH, actionLabel, ping));

        Map<String, String> ph = new LinkedHashMap<>();
        ph.put("player", player.getName());
        ph.put("check", "ModDetection");
        ph.put("vl", "-");
        ph.put("ping", String.valueOf(ping));
        ph.put("action", plugin.messages().raw(actionLabel));
        ph.put("reason", reason);
        ph.put("severity", "HIGH");
        ph.put("mods", mods);

        if (settings.logToConsole) {
            plugin.getLogger().info(plugin.messages().plain("console.flag", ph));
        }
        plugin.alerts().sendDetectionAlert(ph);
        if (kick) {
            plugin.storage().logEvent(now, player.getUniqueId(), player.getName(), "KICK", "ModDetection " + mods);
            player.kick(plugin.messages().get("mods.kick", ph));
        }
    }

    /** Clé de traduction décrivant l'action prise (affichée dans l'alerte, stockée telle quelle en base). */
    private static String actionLabel(ViolationResult result) {
        return switch (result.action()) {
            case KICK -> "action.kick";
            case BAN -> "action.ban";
            case NONE -> result.wouldBe() == Action.KICK ? "action.test-kick"
                    : result.wouldBe() == Action.BAN ? "action.test-ban" : "action.none";
        };
    }

    private static int safePing(Player player) {
        try {
            return player.getPing();
        } catch (Throwable t) {
            return -1;
        }
    }
}

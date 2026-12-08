package fr.nightguard.commands;

import fr.nightguard.NightGuard;
import fr.nightguard.checks.Check;
import fr.nightguard.protection.AntiXrayInspector;
import fr.nightguard.protection.XrayProtection;
import fr.nightguard.violations.ViolationRecord;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Commande /ng (alias /nightguard). */
public final class NgCommand implements CommandExecutor, TabCompleter {

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd/MM HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final List<String> SUBS = List.of("help", "reload", "alerts", "info", "violations",
            "history", "reset", "debug", "notifications", "bypass", "checks", "stats", "mods");
    private static final List<String> NEEDS_PLAYER = List.of("info", "violations", "history", "reset", "debug", "bypass");

    private final NightGuard plugin;

    public NgCommand(NightGuard plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        String permission = permissionFor(sub);
        if (permission == null) {
            send(sender, "command.unknown", Map.of());
            return true;
        }
        if (!sender.hasPermission(permission)) {
            send(sender, "command.no-permission", Map.of());
            return true;
        }
        try {
            switch (sub) {
                case "help" -> help(sender);
                case "reload" -> reload(sender);
                case "alerts" -> toggleAlerts(sender, false);
                case "notifications" -> toggleAlerts(sender, true);
                case "checks" -> checks(sender);
                case "stats" -> stats(sender);
                case "mods" -> mods(sender, args);
                default -> playerCommand(sender, sub, args);
            }
        } catch (RuntimeException e) {
            plugin.getLogger().warning("Erreur dans /ng " + sub + " : " + e);
            send(sender, "command.error", Map.of());
        }
        return true;
    }

    private static String permissionFor(String sub) {
        return switch (sub) {
            case "help", "checks", "stats", "mods" -> "nightguard.admin";
            case "reload" -> "nightguard.reload";
            case "alerts", "notifications" -> "nightguard.alerts";
            case "info", "violations", "history", "reset" -> "nightguard.violations";
            case "debug" -> "nightguard.debug";
            case "bypass" -> "nightguard.admin";
            default -> null;
        };
    }

    // ------------------------------------------------------------------ sous-commandes

    private void help(CommandSender sender) {
        for (var line : plugin.messages().getList("help.lines", Map.of("version", plugin.getPluginMeta().getVersion()))) {
            sender.sendMessage(line);
        }
    }

    private void reload(CommandSender sender) {
        List<String> problems = plugin.reloadAll();
        send(sender, "command.reloaded", Map.of("problems", String.valueOf(problems.size())));
        for (String p : problems) {
            send(sender, "command.reload-problem", Map.of("problem", p));
        }
    }

    private void toggleAlerts(CommandSender sender, boolean notifications) {
        if (!(sender instanceof Player player)) {
            send(sender, "command.players-only", Map.of());
            return;
        }
        boolean on = notifications ? plugin.alerts().toggleNotifications(player.getUniqueId())
                : plugin.alerts().toggleAlerts(player.getUniqueId());
        String key = (notifications ? "notifications." : "alerts.") + (on ? "enabled" : "disabled");
        send(sender, key, Map.of());
    }

    private void checks(CommandSender sender) {
        send(sender, "checks.header", Map.of());
        for (Check c : plugin.checks()) {
            send(sender, c.isEnabled() ? "checks.line-on" : "checks.line-off", Map.of("check", c.name()));
        }
        send(sender, plugin.xray().isEnabled() ? "checks.line-on" : "checks.line-off", Map.of("check", "XrayProtection"));
        if (plugin.xray().isEnabled()) {
            for (AntiXrayInspector.WorldReport r : plugin.xray().inspectAll()) {
                String key = !r.enabled() ? "xray.status-disabled" : r.fullyProtected() ? "xray.status-ok" : "xray.status-incomplete";
                send(sender, key, XrayProtection.placeholders(r));
            }
        }
        var vs = plugin.settings().violations;
        send(sender, vs.testMode() ? "checks.mode-test" : vs.alertOnly() ? "checks.mode-alert" : "checks.mode-enforce", Map.of());
    }

    private void mods(CommandSender sender, String[] args) {
        var registry = plugin.modRegistry();
        if (args.length >= 3 && (args[1].equalsIgnoreCase("allow") || args[1].equalsIgnoreCase("forbid"))) {
            boolean forbid = args[1].equalsIgnoreCase("forbid");
            var entry = registry.get(args[2]);
            if (entry == null) {
                send(sender, "mods.unknown", Map.of("id", args[2]));
                return;
            }
            registry.setForbidden(args[2], forbid, r -> Bukkit.getScheduler().runTaskAsynchronously(plugin, r));
            send(sender, forbid ? "mods.now-forbidden" : "mods.now-allowed", Map.of("name", entry.name()));
        }
        send(sender, "mods.header", Map.of());
        var entries = registry.all();
        send(sender, "mods.forbidden-title", Map.of());
        for (var e : entries) {
            if (e.forbidden()) {
                sendModLine(sender, "mods.forbidden-line", "mods.hover-allow", "/ng mods allow " + e.id(), e);
            }
        }
        send(sender, "mods.allowed-title", Map.of());
        for (var e : entries) {
            if (!e.forbidden()) {
                sendModLine(sender, "mods.allowed-line", "mods.hover-forbid", "/ng mods forbid " + e.id(), e);
            }
        }
        send(sender, "mods.footer", Map.of());
    }

    private void sendModLine(CommandSender sender, String lineKey, String hoverKey, String command,
                             fr.nightguard.checks.mods.ModEntry e) {
        Map<String, String> ph = Map.of("name", e.name(), "id", e.id(), "category", e.category());
        sender.sendMessage(plugin.messages().get(lineKey, ph)
                .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand(command))
                .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(plugin.messages().get(hoverKey, ph))));
    }

    private void stats(CommandSender sender) {
        double tps;
        try {
            tps = Math.min(20.0, Bukkit.getTPS()[0]);
        } catch (Throwable t) {
            tps = 20.0;
        }
        Map<String, String> ph = new LinkedHashMap<>();
        ph.put("flags", String.valueOf(plugin.violations().totalFlags()));
        ph.put("kicks", String.valueOf(plugin.violations().totalKicks()));
        ph.put("bans", String.valueOf(plugin.violations().totalBans()));
        ph.put("tracked", String.valueOf(plugin.violations().trackedPlayers()));
        ph.put("movement", String.valueOf(plugin.movement().trackedPlayers()));
        ph.put("tps", String.format(Locale.ROOT, "%.1f", tps));
        for (var line : plugin.messages().getList("stats.lines", ph)) {
            sender.sendMessage(line);
        }
    }

    private void playerCommand(CommandSender sender, String sub, String[] args) {
        if (NEEDS_PLAYER.contains(sub) && args.length < 2) {
            send(sender, "command.usage", Map.of("usage", "/ng " + sub + " <joueur>"));
            return;
        }
        String name = args[1];
        if (sub.equals("history")) {
            history(sender, name);
            return;
        }
        Player target = Bukkit.getPlayerExact(name);
        if (target == null) {
            send(sender, "command.player-not-found", Map.of("player", name));
            return;
        }
        UUID id = target.getUniqueId();
        long now = System.currentTimeMillis();
        switch (sub) {
            case "info" -> {
                Map<String, String> ph = new LinkedHashMap<>();
                ph.put("player", target.getName());
                ph.put("ping", String.valueOf(target.getPing()));
                ph.put("gamemode", target.getGameMode().name());
                ph.put("bypass", String.valueOf(plugin.exemptions().isExempt(target)));
                ph.put("total", String.format(Locale.ROOT, "%.1f",
                        plugin.violations().snapshot(id, now).values().stream().mapToDouble(Double::doubleValue).sum()));
                for (var line : plugin.messages().getList("info.lines", ph)) {
                    sender.sendMessage(line);
                }
            }
            case "violations" -> {
                Map<String, Double> vls = plugin.violations().snapshot(id, now);
                if (vls.isEmpty()) {
                    send(sender, "violations.none", Map.of("player", target.getName()));
                    return;
                }
                send(sender, "violations.header", Map.of("player", target.getName()));
                vls.forEach((check, vl) -> send(sender, "violations.line",
                        Map.of("check", check, "vl", String.format(Locale.ROOT, "%.1f", vl))));
            }
            case "reset" -> {
                plugin.violations().reset(id);
                plugin.storage().clearHistory(id);
                send(sender, "command.reset", Map.of("player", target.getName()));
            }
            case "debug" -> {
                if (!(sender instanceof Player staff)) {
                    send(sender, "command.players-only", Map.of());
                    return;
                }
                boolean on = plugin.movement().toggleDebug(staff.getUniqueId(), id);
                send(sender, on ? "debug.enabled" : "debug.disabled", Map.of("player", target.getName()));
            }
            case "bypass" -> {
                boolean on = plugin.exemptions().toggle(id);
                send(sender, on ? "bypass.enabled" : "bypass.disabled", Map.of("player", target.getName()));
            }
            default -> send(sender, "command.unknown", Map.of());
        }
    }

    private void history(CommandSender sender, String name) {
        Player online = Bukkit.getPlayerExact(name);
        UUID id;
        String display;
        if (online != null) {
            id = online.getUniqueId();
            display = online.getName();
        } else {
            OfflinePlayer offline = Bukkit.getOfflinePlayerIfCached(name);
            if (offline == null) {
                send(sender, "command.player-not-found", Map.of("player", name));
                return;
            }
            id = offline.getUniqueId();
            display = offline.getName() == null ? name : offline.getName();
        }
        final String shown = display;
        plugin.storage().history(id, 15).whenComplete((records, error) ->
                // Retour sur le thread principal avant tout envoi de message.
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (error != null) {
                        send(sender, "command.error", Map.of());
                        return;
                    }
                    if (records.isEmpty()) {
                        send(sender, "history.none", Map.of("player", shown));
                        return;
                    }
                    send(sender, "history.header", Map.of("player", shown, "count", String.valueOf(records.size())));
                    for (ViolationRecord r : records) {
                        Map<String, String> ph = new LinkedHashMap<>();
                        ph.put("time", DATE.format(Instant.ofEpochMilli(r.timestamp())));
                        ph.put("check", r.check());
                        ph.put("vl", String.format(Locale.ROOT, "%.1f", r.vl()));
                        ph.put("severity", r.severity().name());
                        ph.put("reason", r.reason() == null ? "" : r.reason());
                        send(sender, "history.line", ph);
                    }
                }));
    }

    private void send(CommandSender sender, String key, Map<String, String> placeholders) {
        sender.sendMessage(plugin.messages().get(key, placeholders));
    }

    // ------------------------------------------------------------------ complétion

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            for (String s : SUBS) {
                String perm = permissionFor(s);
                if (s.startsWith(prefix) && perm != null && sender.hasPermission(perm)) {
                    out.add(s);
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("mods")) {
            for (String o : List.of("list", "allow", "forbid")) {
                if (o.startsWith(args[1].toLowerCase(Locale.ROOT))) {
                    out.add(o);
                }
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("mods")) {
            for (var e : plugin.modRegistry().all()) {
                if (e.id().startsWith(args[2].toLowerCase(Locale.ROOT))) {
                    out.add(e.id());
                }
            }
        } else if (args.length == 2 && NEEDS_PLAYER.contains(args[0].toLowerCase(Locale.ROOT))) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    out.add(p.getName());
                }
            }
        }
        return out;
    }
}

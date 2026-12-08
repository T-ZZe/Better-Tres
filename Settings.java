package fr.nightguard.configuration;

import fr.nightguard.violations.Severity;
import fr.nightguard.violations.ViolationSettings;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Valeurs de configuration validées. Toute valeur invalide est remplacée par sa valeur par défaut
 * et signalée dans la liste de problèmes (affichée au démarrage et au rechargement).
 */
public final class Settings {

    // general
    public final String language;
    public final boolean debug;
    public final boolean notifications;
    public final boolean logToConsole;

    // checks
    public final boolean flyEnabled;
    public final boolean speedEnabled;
    public final boolean xrayEnabled;
    public final boolean modDetectionEnabled;
    public final boolean modKickOnDetect;
    public final boolean modExemptOps;
    public final long modCheckDelayTicks;

    // punishments / alerts
    public final boolean alerts;
    public final Severity alertMinSeverity;
    public final String banCommand;
    public final ViolationSettings violations;
    public final long staleAfterMs;

    // movement
    public final double minTps;
    public final long graceVelocityMs;
    public final long graceTeleportMs;
    public final long graceElytraMs;
    public final long graceRiptideMs;
    public final long graceBounceMs;
    public final long graceFlightMs;
    public final int flyBufferThreshold;
    public final double flyWeight;
    public final double flyVerticalTolerance;
    public final int speedBufferThreshold;
    public final double speedWeight;
    public final double speedMaxHorizontal;

    // xray
    public final boolean xrayCheckOnStartup;
    public final boolean xrayNotifyOnJoin;
    public final List<String> xrayExpectedBlocks;
    public final List<String> xrayIgnoredWorlds;

    // storage
    public final int maxHistoryPerPlayer;

    private Settings(Reader r) {
        this.language = r.string("general.language", "fr", s -> s.equals("fr") || s.equals("en"));
        this.debug = r.bool("general.debug", false);
        this.notifications = r.bool("general.notifications", true);
        this.logToConsole = r.bool("general.log-to-console", true);

        this.flyEnabled = r.bool("checks.fly", true);
        this.speedEnabled = r.bool("checks.speed", true);
        this.xrayEnabled = r.bool("checks.xray-protection", true);
        this.modDetectionEnabled = r.bool("checks.mod-detection", true);
        this.modKickOnDetect = r.bool("mod-detection.kick-on-detect", true);
        this.modExemptOps = r.bool("mod-detection.exempt-ops", true);
        this.modCheckDelayTicks = (long) r.number("mod-detection.first-check-delay-ticks", 40, 1, 1200);

        this.alerts = r.bool("punishments.alerts", true);
        this.alertMinSeverity = Severity.parse(r.string("alerts.min-severity", "MEDIUM",
                s -> Severity.parse(s, null) != null), Severity.MEDIUM);
        this.banCommand = r.string("punishments.ban-command",
                "ban {player} NightGuard : comportement anormal répété", s -> s.contains("{player}"));

        ViolationSettings defaults = ViolationSettings.defaults();
        ViolationSettings parsed = new ViolationSettings(
                r.number("violations.warning-threshold", defaults.warningThreshold(), 0.1, 10_000),
                r.number("violations.kick-threshold", defaults.kickThreshold(), 0.1, 10_000),
                r.number("violations.ban-threshold", defaults.banThreshold(), 0.1, 100_000),
                (int) r.number("violations.min-flags-for-ban", defaults.minFlagsForBan(), 1, 100_000),
                r.number("violations.kick-reset-ratio", defaults.kickResetRatio(), 0, 0.99),
                r.bool("punishments.automatic-kick", defaults.automaticKick()),
                r.bool("punishments.automatic-ban", defaults.automaticBan()),
                r.bool("violations.decay-enabled", defaults.decayEnabled()),
                r.number("violations.decay-per-minute", defaults.decayPerMinute(), 0, 1000),
                r.bool("punishments.test-mode", defaults.testMode()),
                r.bool("punishments.alert-only", defaults.alertOnly()));
        List<String> consistency = parsed.validate();
        if (!consistency.isEmpty()) {
            for (String error : consistency) {
                r.problems.add(error + " : valeurs par défaut utilisées");
            }
            // Conserver les booléens de l'utilisateur, remettre les seuils par défaut.
            parsed = new ViolationSettings(defaults.warningThreshold(), defaults.kickThreshold(),
                    defaults.banThreshold(), defaults.minFlagsForBan(), defaults.kickResetRatio(),
                    parsed.automaticKick(), parsed.automaticBan(), parsed.decayEnabled(),
                    parsed.decayPerMinute(), parsed.testMode(), parsed.alertOnly());
        }
        this.violations = parsed;
        this.staleAfterMs = (long) (r.number("violations.stale-after-minutes", 10, 1, 1440) * 60_000L);

        this.minTps = r.number("movement.min-tps", 17.0, 5, 20);
        this.graceVelocityMs = (long) r.number("movement.grace-ms.velocity", 1500, 0, 30_000);
        this.graceTeleportMs = (long) r.number("movement.grace-ms.teleport", 1500, 0, 30_000);
        this.graceElytraMs = (long) r.number("movement.grace-ms.elytra", 2500, 0, 30_000);
        this.graceRiptideMs = (long) r.number("movement.grace-ms.riptide", 3000, 0, 30_000);
        this.graceBounceMs = (long) r.number("movement.grace-ms.bounce", 3000, 0, 30_000);
        this.graceFlightMs = (long) r.number("movement.grace-ms.flight-end", 2000, 0, 30_000);
        this.flyBufferThreshold = (int) r.number("movement.fly.buffer-threshold", 3, 1, 100);
        this.flyWeight = r.number("movement.fly.vl-per-flag", 1.0, 0.01, 100);
        this.flyVerticalTolerance = r.number("movement.fly.vertical-tolerance", 0.03, 0.001, 1);
        this.speedBufferThreshold = (int) r.number("movement.speed.buffer-threshold", 3, 1, 100);
        this.speedWeight = r.number("movement.speed.vl-per-flag", 1.0, 0.01, 100);
        this.speedMaxHorizontal = r.number("movement.speed.max-horizontal", 0.42, 0.2, 5);

        this.xrayCheckOnStartup = r.bool("xray.check-on-startup", true);
        this.xrayNotifyOnJoin = r.bool("xray.notify-staff-on-join", true);
        List<String> expected = new ArrayList<>();
        for (String s : r.section.getStringList("xray.expected-hidden-blocks")) {
            expected.add(normalizeBlockName(s));
        }
        this.xrayExpectedBlocks = List.copyOf(expected);
        List<String> ignored = new ArrayList<>();
        for (String w : r.section.getStringList("xray.ignored-worlds")) {
            ignored.add(w.trim().toLowerCase(Locale.ROOT));
        }
        this.xrayIgnoredWorlds = List.copyOf(ignored);

        this.maxHistoryPerPlayer = (int) r.number("storage.max-history-per-player", 1000, 10, 1_000_000);
    }

    public static String normalizeBlockName(String raw) {
        String s = raw.trim().toLowerCase(Locale.ROOT);
        return s.startsWith("minecraft:") ? s.substring("minecraft:".length()) : s;
    }

    /** Charge et valide la configuration. {@code problems} reçoit un message par valeur corrigée. */
    public static Settings load(ConfigurationSection root, List<String> problems) {
        return new Settings(new Reader(root, problems));
    }

    private static final class Reader {
        final ConfigurationSection section;
        final List<String> problems;

        Reader(ConfigurationSection section, List<String> problems) {
            this.section = section;
            this.problems = problems;
        }

        boolean bool(String path, boolean def) {
            if (!section.contains(path)) {
                return def;
            }
            if (!section.isBoolean(path)) {
                problems.add(path + " doit être true/false (valeur par défaut : " + def + ")");
                return def;
            }
            return section.getBoolean(path);
        }

        double number(String path, double def, double min, double max) {
            if (!section.contains(path)) {
                return def;
            }
            if (!(section.isInt(path) || section.isDouble(path) || section.isLong(path))) {
                problems.add(path + " doit être un nombre (valeur par défaut : " + def + ")");
                return def;
            }
            double v = section.getDouble(path);
            if (Double.isNaN(v) || v < min || v > max) {
                problems.add(path + " doit être entre " + min + " et " + max + " (valeur par défaut : " + def + ")");
                return def;
            }
            return v;
        }

        String string(String path, String def, java.util.function.Predicate<String> valid) {
            String v = section.getString(path);
            if (v == null) {
                return def;
            }
            if (!valid.test(v)) {
                problems.add(path + " a une valeur invalide : « " + v + " » (valeur par défaut : " + def + ")");
                return def;
            }
            return v;
        }
    }
}

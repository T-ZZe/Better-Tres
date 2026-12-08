package fr.nightguard;

import fr.nightguard.checks.mods.ModDetectionCheck;
import fr.nightguard.checks.mods.ModRegistry;
import fr.nightguard.checks.movement.FlyCheck;
import fr.nightguard.checks.movement.MovementTracker;
import fr.nightguard.checks.movement.SpeedCheck;
import fr.nightguard.commands.NgCommand;
import fr.nightguard.configuration.Messages;
import fr.nightguard.configuration.Settings;
import fr.nightguard.notifications.AlertService;
import fr.nightguard.protection.XrayProtection;
import fr.nightguard.punishments.PunishmentService;
import fr.nightguard.storage.SqliteStorage;
import fr.nightguard.storage.Storage;
import fr.nightguard.utils.Exemptions;
import fr.nightguard.violations.ViolationManager;
import fr.nightguard.violations.ViolationSettings;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Point d'entrée du plugin NightGuard AntiCheat. */
public final class NightGuard extends JavaPlugin {

    private volatile Settings settings;
    private Messages messages;
    private ViolationManager violations;
    private Storage storage;
    private AlertService alerts;
    private PunishmentService punishments;
    private Exemptions exemptions;
    private MovementTracker movement;
    private XrayProtection xray;
    private FlyCheck flyCheck;
    private SpeedCheck speedCheck;
    private ModRegistry modRegistry;
    private ModDetectionCheck modDetection;
    private BukkitTask maintenanceTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        messages = new Messages(this);
        exemptions = new Exemptions();
        alerts = new AlertService(this);
        punishments = new PunishmentService(this);
        xray = new XrayProtection(this);

        List<String> problems = new ArrayList<>();
        settings = Settings.load(getConfig(), problems);
        reportProblems(problems);
        messages.load(settings.language);
        violations = new ViolationManager(settings.violations);

        try {
            storage = new SqliteStorage(new File(getDataFolder(), "nightguard.db"),
                    settings.maxHistoryPerPlayer, getLogger());
        } catch (RuntimeException e) {
            getLogger().severe("Stockage indisponible, NightGuard est désactivé : " + e.getMessage());
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        if (!new File(getDataFolder(), "mods.yml").exists()) {
            saveResource("mods.yml", false);
        }
        modRegistry = new ModRegistry(new File(getDataFolder(), "mods.yml"), getLogger());
        modRegistry.load();
        exemptions.setExemptOps(settings.modExemptOps);
        modDetection = new ModDetectionCheck(this, modRegistry);
        Bukkit.getPluginManager().registerEvents(modDetection, this);

        flyCheck = new FlyCheck(this);
        speedCheck = new SpeedCheck(this);
        movement = new MovementTracker(this, flyCheck, speedCheck);
        Bukkit.getPluginManager().registerEvents(movement, this);
        Bukkit.getPluginManager().registerEvents(new NightGuardListener(this), this);

        PluginCommand command = getCommand("ng");
        if (command != null) {
            NgCommand executor = new NgCommand(this);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }

        // Nettoyage mémoire une fois par minute (hors thread principal impossible : accès Bukkit non requis ici).
        maintenanceTask = Bukkit.getScheduler().runTaskTimerAsynchronously(this, () ->
                violations.purgeStale(System.currentTimeMillis(), settings.staleAfterMs), 1200L, 1200L);

        // Les mondes sont chargés une fois le serveur démarré.
        Bukkit.getScheduler().runTask(this, () -> {
            if (settings.xrayCheckOnStartup) {
                xray.checkAndReport();
            }
        });

        getLogger().info("NightGuard " + getPluginMeta().getVersion() + " activé"
                + (settings.violations.testMode() ? " (MODE TEST : aucune sanction ne sera appliquée)" : "") + ".");
    }

    @Override
    public void onDisable() {
        if (maintenanceTask != null) {
            maintenanceTask.cancel();
        }
        if (storage != null) {
            storage.close();
        }
    }

    /** Recharge la configuration et les traductions ; retourne les problèmes détectés. */
    public List<String> reloadAll() {
        reloadConfig();
        List<String> problems = new ArrayList<>();
        Settings loaded = Settings.load(getConfig(), problems);
        this.settings = loaded;
        reportProblems(problems);
        messages.load(loaded.language);
        violations.updateSettings(loaded.violations);
        exemptions.setExemptOps(loaded.modExemptOps);
        modRegistry.load();
        if (loaded.xrayCheckOnStartup) {
            xray.checkAndReport();
        }
        return problems;
    }

    private void reportProblems(List<String> problems) {
        for (String p : problems) {
            getLogger().warning("Configuration : " + p);
        }
    }

    public Settings settings() {
        return settings;
    }

    public ViolationSettings violationSettings() {
        return settings.violations;
    }

    public Messages messages() {
        return messages;
    }

    public ViolationManager violations() {
        return violations;
    }

    public Storage storage() {
        return storage;
    }

    public AlertService alerts() {
        return alerts;
    }

    public PunishmentService punishments() {
        return punishments;
    }

    public Exemptions exemptions() {
        return exemptions;
    }

    public MovementTracker movement() {
        return movement;
    }

    public XrayProtection xray() {
        return xray;
    }

    public List<fr.nightguard.checks.Check> checks() {
        return List.of(flyCheck, speedCheck, modDetection);
    }

    public ModRegistry modRegistry() {
        return modRegistry;
    }
}

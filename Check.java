package fr.nightguard.checks;

import fr.nightguard.NightGuard;
import fr.nightguard.violations.ViolationResult;
import org.bukkit.entity.Player;

/** Base d'un check : nom, activation et signalement vers le {@code ViolationManager}. */
public abstract class Check {

    protected final NightGuard plugin;
    private final String name;

    protected Check(NightGuard plugin, String name) {
        this.plugin = plugin;
        this.name = name;
    }

    public String name() {
        return name;
    }

    /** Activation lue dans la configuration courante (prise en compte du /ng reload sans redémarrage). */
    public abstract boolean isEnabled();

    protected final void flag(Player player, double weight, String reason) {
        ViolationResult result = plugin.violations().flag(player.getUniqueId(), name, weight, System.currentTimeMillis());
        try {
            plugin.punishments().handle(player, reason, weight, result);
        } catch (RuntimeException e) {
            // Une erreur de notre part ne doit jamais perturber le serveur.
            plugin.getLogger().warning("Erreur lors du traitement d'une détection : " + e);
        }
    }
}

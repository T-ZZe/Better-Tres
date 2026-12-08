package fr.nightguard.utils;

import org.bukkit.entity.Player;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Exemptions administratives : permission {@code nightguard.bypass} ou bypass temporaire via /ng bypass. */
public final class Exemptions {

    private final Set<UUID> runtimeBypass = ConcurrentHashMap.newKeySet();
    private volatile boolean exemptOps = true;

    public boolean isExempt(Player player) {
        return runtimeBypass.contains(player.getUniqueId()) || player.hasPermission("nightguard.bypass");
    }

    /** Exemption de la détection de mods : bypass, ou opérateur si mod-detection.exempt-ops est activé. */
    public boolean isModExempt(Player player) {
        return isExempt(player) || (exemptOps && player.isOp());
    }

    public void setExemptOps(boolean exemptOps) {
        this.exemptOps = exemptOps;
    }

    /** Bascule le bypass temporaire. Retourne le nouvel état (true = exempté). */
    public boolean toggle(UUID uuid) {
        if (runtimeBypass.remove(uuid)) {
            return false;
        }
        runtimeBypass.add(uuid);
        return true;
    }

    public boolean hasRuntimeBypass(UUID uuid) {
        return runtimeBypass.contains(uuid);
    }

    public void forget(UUID uuid) {
        runtimeBypass.remove(uuid);
    }
}

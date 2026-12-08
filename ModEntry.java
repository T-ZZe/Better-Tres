package fr.nightguard.checks.mods;

import java.util.List;
import java.util.Locale;

/**
 * Un mod ou client connu, identifié par les canaux de plugin qu'il enregistre auprès du serveur
 * et/ou par la marque (brand) du client. Logique pure, sans dépendance Bukkit.
 */
public final class ModEntry {

    private final String id;
    private final String name;
    private final String category;
    private final List<String> channels;
    private final List<String> brands;
    private volatile boolean forbidden;

    public ModEntry(String id, String name, String category, List<String> channels, List<String> brands, boolean forbidden) {
        this.id = id;
        this.name = name;
        this.category = category;
        this.channels = channels.stream().map(s -> s.trim().toLowerCase(Locale.ROOT)).filter(s -> !s.isEmpty()).toList();
        this.brands = brands.stream().map(s -> s.trim().toLowerCase(Locale.ROOT)).filter(s -> !s.isEmpty()).toList();
        this.forbidden = forbidden;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String category() {
        return category;
    }

    public boolean forbidden() {
        return forbidden;
    }

    public void setForbidden(boolean forbidden) {
        this.forbidden = forbidden;
    }

    /**
     * Un motif sans « : » désigne un espace de noms (« xaerominimap » correspond à « xaerominimap:main »).
     * Un motif avec « : » désigne un canal précis (« voxelmap:settings »).
     */
    public boolean matchesChannel(String channel) {
        String c = channel.toLowerCase(Locale.ROOT);
        for (String p : channels) {
            if (p.indexOf(':') >= 0 ? c.equals(p) : (c.equals(p) || c.startsWith(p + ":"))) {
                return true;
            }
        }
        return false;
    }

    public boolean matchesBrand(String brand) {
        if (brand == null) {
            return false;
        }
        String b = brand.toLowerCase(Locale.ROOT);
        for (String p : brands) {
            if (b.contains(p)) {
                return true;
            }
        }
        return false;
    }
}

package fr.nightguard.checks.mods;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.logging.Logger;

/** Liste des mods connus (fichier {@code mods.yml}), avec leur statut interdit/autorisé. */
public final class ModRegistry {

    private final File file;
    private final Logger logger;
    private final Map<String, ModEntry> entries = new LinkedHashMap<>();
    private YamlConfiguration yaml = new YamlConfiguration();

    public ModRegistry(File file, Logger logger) {
        this.file = file;
        this.logger = logger;
    }

    /** (Re)charge le fichier. Les entrées invalides sont ignorées avec un avertissement. */
    public synchronized void load() {
        yaml = YamlConfiguration.loadConfiguration(file);
        entries.clear();
        ConfigurationSection mods = yaml.getConfigurationSection("mods");
        if (mods == null) {
            logger.warning("mods.yml : section « mods » absente, aucune détection de mod active.");
            return;
        }
        for (ModEntry e : parse(mods, logger)) {
            entries.put(e.id(), e);
        }
    }

    public static List<ModEntry> parse(ConfigurationSection mods, Logger logger) {
        List<ModEntry> out = new ArrayList<>();
        for (String id : mods.getKeys(false)) {
            ConfigurationSection s = mods.getConfigurationSection(id);
            if (s == null) {
                logger.warning("mods.yml : l'entrée « " + id + " » est invalide et a été ignorée.");
                continue;
            }
            List<String> channels = s.getStringList("channels");
            List<String> brands = s.getStringList("brands");
            if (channels.isEmpty() && brands.isEmpty()) {
                logger.warning("mods.yml : « " + id + " » n'a ni channels ni brands et a été ignoré.");
                continue;
            }
            out.add(new ModEntry(id.toLowerCase(Locale.ROOT), s.getString("name", id),
                    s.getString("category", "autre"), channels, brands, s.getBoolean("forbidden", true)));
        }
        return out;
    }

    public synchronized List<ModEntry> all() {
        return new ArrayList<>(entries.values());
    }

    public synchronized ModEntry get(String id) {
        return entries.get(id.toLowerCase(Locale.ROOT));
    }

    /** Mods INTERDITS correspondant aux canaux et/ou à la marque donnés. */
    public synchronized List<ModEntry> match(Collection<String> channels, String brand) {
        List<ModEntry> found = new ArrayList<>();
        for (ModEntry e : entries.values()) {
            if (!e.forbidden()) {
                continue;
            }
            boolean hit = e.matchesBrand(brand);
            if (!hit) {
                for (String c : channels) {
                    if (e.matchesChannel(c)) {
                        hit = true;
                        break;
                    }
                }
            }
            if (hit) {
                found.add(e);
            }
        }
        return found;
    }

    /** Change le statut d'un mod. Retourne false si l'identifiant est inconnu. */
    public synchronized boolean setForbidden(String id, boolean forbidden, Executor asyncWriter) {
        ModEntry e = entries.get(id.toLowerCase(Locale.ROOT));
        if (e == null) {
            return false;
        }
        e.setForbidden(forbidden);
        yaml.set("mods." + e.id() + ".forbidden", forbidden);
        String snapshot = yaml.saveToString();
        // Écriture sur disque hors du thread principal.
        asyncWriter.execute(() -> {
            try {
                Files.writeString(file.toPath(), snapshot, StandardCharsets.UTF_8);
            } catch (IOException ex) {
                logger.warning("Impossible d'enregistrer mods.yml : " + ex.getMessage());
            }
        });
        return true;
    }
}

package fr.nightguard.protection;

import fr.nightguard.configuration.Settings;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Lit (en lecture seule) la configuration Anti-Xray native de Paper : {@code config/paper-world-defaults.yml}
 * et, pour chaque monde, {@code paper-world.yml}. NightGuard ne modifie jamais ces fichiers.
 */
public final class AntiXrayInspector {

    /** Résultat pour un monde. {@code missingBlocks} n'a de sens que pour engine-mode 2 et 3. */
    public record WorldReport(String world, boolean enabled, int engineMode, List<String> missingBlocks) {
        public boolean fullyProtected() {
            return enabled && (engineMode == 1 || missingBlocks.isEmpty());
        }
    }

    private AntiXrayInspector() {
    }

    /**
     * @param serverRoot     dossier racine du serveur (contient config/)
     * @param worldName      nom du monde
     * @param worldFolder    dossier du monde (peut contenir paper-world.yml)
     * @param expectedBlocks blocs attendus dans hidden-blocks (noms normalisés)
     */
    public static WorldReport inspect(File serverRoot, String worldName, File worldFolder, List<String> expectedBlocks) {
        YamlConfiguration defaults = load(new File(serverRoot, "config/paper-world-defaults.yml"));
        YamlConfiguration override = load(new File(worldFolder, "paper-world.yml"));

        boolean enabled = pickBoolean(override, defaults, "anti-xray.enabled", false);
        int mode = pickEngineMode(override, defaults);
        Set<String> hidden = new HashSet<>();
        for (String s : pickList(override, defaults, "anti-xray.hidden-blocks")) {
            hidden.add(Settings.normalizeBlockName(s));
        }
        List<String> missing = new ArrayList<>();
        for (String expected : expectedBlocks) {
            if (!hidden.contains(expected)) {
                missing.add(expected);
            }
        }
        return new WorldReport(worldName, enabled, mode, missing);
    }

    private static YamlConfiguration load(File file) {
        return file.isFile() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
    }

    private static boolean pickBoolean(YamlConfiguration override, YamlConfiguration defaults, String path, boolean def) {
        if (override.isBoolean(path)) {
            return override.getBoolean(path);
        }
        return defaults.isBoolean(path) ? defaults.getBoolean(path) : def;
    }

    /** engine-mode peut être un entier (1, 2, 3) ou un nom de mode selon la version de la configuration. */
    private static int pickEngineMode(YamlConfiguration override, YamlConfiguration defaults) {
        Object raw = override.contains("anti-xray.engine-mode")
                ? override.get("anti-xray.engine-mode") : defaults.get("anti-xray.engine-mode");
        if (raw instanceof Number n) {
            return n.intValue();
        }
        if (raw instanceof String s) {
            String v = s.trim().toUpperCase(java.util.Locale.ROOT);
            return switch (v) {
                case "HIDE", "1" -> 1;
                case "OBFUSCATE", "2" -> 2;
                case "OBFUSCATE_LAYER", "3" -> 3;
                default -> 1;
            };
        }
        return 1;
    }

    private static List<String> pickList(YamlConfiguration override, YamlConfiguration defaults, String path) {
        if (override.isList(path)) {
            return override.getStringList(path);
        }
        return defaults.getStringList(path);
    }
}

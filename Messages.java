package fr.nightguard.configuration;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Traductions (MiniMessage). Les fichiers {@code languages/fr.yml} et {@code en.yml} sont copiés dans le
 * dossier du plugin ; les clés manquantes retombent sur la version embarquée dans le JAR.
 */
public final class Messages {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final JavaPlugin plugin;
    private volatile YamlConfiguration active;

    public Messages(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load(String language) {
        String path = "languages/" + language + ".yml";
        File file = new File(plugin.getDataFolder(), path);
        if (!file.exists()) {
            plugin.saveResource(path, false);
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        try (Reader reader = new InputStreamReader(
                java.util.Objects.requireNonNull(plugin.getResource(path)), StandardCharsets.UTF_8)) {
            cfg.setDefaults(YamlConfiguration.loadConfiguration(reader));
        } catch (Exception e) {
            plugin.getLogger().warning("Impossible de charger les traductions embarquées : " + e.getMessage());
        }
        this.active = cfg;
    }

    public String raw(String key) {
        YamlConfiguration cfg = active;
        String value = cfg == null ? null : cfg.getString(key);
        return value == null ? key : value;
    }

    public List<String> rawList(String key) {
        YamlConfiguration cfg = active;
        List<String> list = cfg == null ? List.of() : cfg.getStringList(key);
        return list.isEmpty() ? List.of(key) : list;
    }

    public Component get(String key) {
        return get(key, Map.of());
    }

    public Component get(String key, Map<String, String> placeholders) {
        return parse(raw(key), placeholders);
    }

    public List<Component> getList(String key, Map<String, String> placeholders) {
        List<Component> out = new ArrayList<>();
        for (String line : rawList(key)) {
            out.add(parse(line, placeholders));
        }
        return out;
    }

    /** Texte brut (sans mise en forme) pour les journaux console. */
    public String plain(String key, Map<String, String> placeholders) {
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(get(key, placeholders));
    }

    private static Component parse(String template, Map<String, String> placeholders) {
        String text = template;
        for (Map.Entry<String, String> e : placeholders.entrySet()) {
            text = text.replace("{" + e.getKey() + "}", MM.escapeTags(e.getValue()));
        }
        return MM.deserialize(text);
    }
}

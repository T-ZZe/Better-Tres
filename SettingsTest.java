package fr.nightguard.configuration;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SettingsTest {

    private static YamlConfiguration defaultConfig() throws Exception {
        try (Reader r = new InputStreamReader(
                SettingsTest.class.getResourceAsStream("/config.yml"), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(r);
        }
    }

    @Test
    void shippedConfigIsValidAndSafeByDefault() throws Exception {
        List<String> problems = new ArrayList<>();
        Settings s = Settings.load(defaultConfig(), problems);
        assertTrue(problems.isEmpty(), problems.toString());
        assertTrue(s.violations.testMode(), "le mode test doit être actif par défaut");
        assertFalse(s.violations.automaticBan(), "pas de ban automatique par défaut");
        assertEquals("fr", s.language);
        assertTrue(s.xrayExpectedBlocks.contains("diamond_ore"));
        assertTrue(s.xrayExpectedBlocks.contains("ancient_debris"));
    }

    @Test
    void invalidValuesFallBackToDefaultsAndAreReported() throws Exception {
        YamlConfiguration cfg = defaultConfig();
        cfg.set("general.language", "klingon");
        cfg.set("movement.fly.buffer-threshold", -4);
        cfg.set("punishments.automatic-kick", "peut-être");
        cfg.set("alerts.min-severity", "ENORME");
        List<String> problems = new ArrayList<>();
        Settings s = Settings.load(cfg, problems);
        assertEquals(4, problems.size(), problems.toString());
        assertEquals("fr", s.language);
        assertEquals(3, s.flyBufferThreshold);
        assertTrue(s.violations.automaticKick());
    }

    @Test
    void incoherentThresholdsAreReplacedByDefaults() throws Exception {
        YamlConfiguration cfg = defaultConfig();
        cfg.set("violations.kick-threshold", 3); // < warning-threshold
        List<String> problems = new ArrayList<>();
        Settings s = Settings.load(cfg, problems);
        assertFalse(problems.isEmpty());
        assertEquals(15, s.violations.kickThreshold());
    }

    @Test
    void blockNamesAreNormalized() {
        assertEquals("diamond_ore", Settings.normalizeBlockName("minecraft:Diamond_Ore "));
    }
}

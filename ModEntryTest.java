package fr.nightguard.checks.mods;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModEntryTest {

    private static ModEntry minimap(boolean forbidden) {
        return new ModEntry("xaero", "Xaero's Minimap", "minimap", List.of("xaerominimap", "voxelmap:settings"), List.of(), forbidden);
    }

    @Test
    void namespacePatternMatchesAllChannelsOfThatNamespaceOnly() {
        ModEntry e = minimap(true);
        assertTrue(e.matchesChannel("xaerominimap:main"));
        assertTrue(e.matchesChannel("XaeroMinimap:Main"));
        assertTrue(e.matchesChannel("xaerominimap"));
        assertFalse(e.matchesChannel("xaerominimap2:main"));
        assertFalse(e.matchesChannel("minecraft:brand"));
    }

    @Test
    void exactChannelPatternDoesNotMatchOtherChannelsOfTheNamespace() {
        ModEntry e = minimap(true);
        assertTrue(e.matchesChannel("voxelmap:settings"));
        assertFalse(e.matchesChannel("voxelmap:other"));
    }

    @Test
    void brandMatchIsCaseInsensitiveAndNullSafe() {
        ModEntry e = new ModEntry("c", "Clients", "client", List.of(), List.of("wurst", "meteor"), true);
        assertTrue(e.matchesBrand("Wurst-Client 7"));
        assertTrue(e.matchesBrand("fabric+METEOR"));
        assertFalse(e.matchesBrand("vanilla"));
        assertFalse(e.matchesBrand("fabric"));
        assertFalse(e.matchesBrand(null));
    }

    @Test
    void entryWithoutPatternsNeverMatches() {
        ModEntry e = new ModEntry("x", "X", "autre", List.of(), List.of(), true);
        assertFalse(e.matchesChannel("anything:here"));
        assertFalse(e.matchesBrand("anything"));
    }

    @Test
    void forbiddenFlagCanBeToggled() {
        ModEntry e = minimap(true);
        e.setForbidden(false);
        assertFalse(e.forbidden());
    }
}

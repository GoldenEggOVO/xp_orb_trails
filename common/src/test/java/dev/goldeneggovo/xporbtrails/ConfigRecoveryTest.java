package dev.goldeneggovo.xporbtrails;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class ConfigRecoveryTest {
    @TempDir Path directory;

    @Test void isolatesInvalidAdvancedFieldsWithoutDestroyingTheOriginal() throws Exception {
        var file = directory.resolve("xp_orb_trails.json");
        String original = """
                {"width":0.37,"advanced":{"body":{"type":"planet","radiuss":1},"trail":{"geometry":"ribbn"},
                "scene":[{"type":"stars"},{"type":"bad"},{"type":"wake"}],"optics":{"type":"heat","radius":"oops"}},
                "savedProfiles":[{"name":"test","advanced":{"pickup":{"type":"rebound"},"trail":false}}]}
                """;
        Files.writeString(file, original);
        XpOrbTrailsClient.initialize(directory);
        var c = XpOrbTrailsClient.CONFIG;
        assertEquals(0.37, c.width);
        assertTrue(c.advanced.has("body"));
        assertFalse(c.advanced.has("trail"));
        assertEquals(2, c.advanced.getAsJsonArray("scene").size());
        assertTrue(c.savedProfiles.getFirst().advanced.has("pickup"));
        assertEquals(original, Files.readString(file));
        for (String key : new String[]{"body.radiuss", "optics.radius", "scene[1]", "savedProfiles[0].advanced.trail"})
            assertTrue(XpOrbTrailsClient.diagnostics().stream().anyMatch(msg -> msg.contains(key)), key);
        XpOrbTrailsClient.saveConfig();
        assertEquals(original, Files.readString(directory.resolve("xp_orb_trails.json.broken")));
        XpOrbTrailsClient.initialize(directory);
        assertTrue(XpOrbTrailsClient.CONFIG.advanced.has("body"));
    }

    @Test void failedWritesKeepTheDraftAndDoNotDeleteSomeoneElsesTempFile() throws Exception {
        XpOrbTrailsClient.initialize(directory);
        Path file = XpOrbTrailsClient.configPath();
        Path oldTemp = Files.writeString(directory.resolve("xp_orb_trails.json.tmp"), "busy");
        Path previous = Files.move(file, directory.resolve("last.json"));
        Files.createDirectory(file);
        Files.writeString(file.resolve("busy"), "locked");
        XpOrbTrailsClient.CONFIG.width = 0.24;
        assertFalse(XpOrbTrailsClient.saveConfig());
        assertEquals(0.24, XpOrbTrailsClient.CONFIG.width);
        assertEquals("busy", Files.readString(oldTemp));
        Files.move(file, directory.resolve("blocked"));
        Files.move(previous, file);
        assertTrue(XpOrbTrailsClient.saveConfig());
        XpOrbTrailsClient.initialize(directory);
        assertEquals(0.24, XpOrbTrailsClient.CONFIG.width);
    }

    @Test void oldPalettesAndProfilesBecomeStableAndRemainEditable() throws Exception {
        Files.writeString(directory.resolve("xp_orb_trails.json"), """
                {"savedPresets":[{"name":"legacy"}],"savedProfiles":[{"name":"A","id":"same"},
                {"name":"B","id":"same"},{"name":"C","advanced":true,"width":0.27}]}
                """);
        XpOrbTrailsClient.initialize(directory);
        TrailConfig c = XpOrbTrailsClient.CONFIG;
        assertEquals(0.27, c.savedProfiles.getLast().width);
        var ids = c.savedProfiles.stream().map(profile -> profile.id).toList();
        assertEquals(3, ids.stream().distinct().count());
        assertEquals("gradient", c.savedPresets.getFirst().colorMode);
        c.savedPresets.add(new TrailConfig.SavedPreset("red", 1, 2, new int[0], "solid"));
        c.favoriteProfiles.add(ids.getFirst());
        assertTrue(XpOrbTrailsClient.saveConfig());
        XpOrbTrailsClient.initialize(directory);
        c = XpOrbTrailsClient.CONFIG;
        assertEquals(ids, c.savedProfiles.stream().map(profile -> profile.id).toList());
        assertEquals(ids.getFirst(), c.favoriteProfiles.getFirst());
        assertEquals("solid", c.savedPresets.getLast().colorMode);
    }
}

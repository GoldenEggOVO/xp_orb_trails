package dev.goldeneggovo.xporbtrails;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MenuProfilesTest {
    @Test
    void reloadDistinguishesSourceUpdatesAndLocalEditsWithoutApplyingEither() {
        var c = new TrailConfig();
        c.enabled = false;
        c.trailCap = 15;
        c.renderRange = 67;
        var file = new TrailConfig.SavedProfile("Example", new TrailConfig());
        file.width = .52;
        MenuProfiles.apply(c, "profiles/file.json", file, false);
        assertFalse(c.enabled);
        assertEquals(15, c.trailCap);
        assertEquals(67, c.renderRange);
        assertEquals(.52, c.width);
        c.favoriteProfiles.add(c.activeProfileId);
        var gson = new Gson();
        var reloaded = gson.fromJson(gson.toJson(c), TrailConfig.class).sanitized();
        var source = gson.fromJson(gson.toJson(file), TrailConfig.SavedProfile.class);
        assertEquals(List.of(reloaded.activeProfileId), reloaded.favoriteProfiles);
        assertFalse(MenuProfiles.modified(reloaded));
        assertFalse(MenuProfiles.updated(reloaded, source));
        reloaded.width = .4;
        assertTrue(MenuProfiles.modified(reloaded));
        assertFalse(MenuProfiles.updated(reloaded, source));
        source.width = .7;
        assertTrue(MenuProfiles.updated(reloaded, source));
        assertEquals(.4, reloaded.width);
    }

    @Test
    void undoRestoresBothAppearanceAndIdentityAndPreservesPlayerLibraries() {
        var c = new TrailConfig();
        c.gradientStops = new int[]{42};
        c.advanced = JsonParser.parseString("{\"body\":{\"type\":\"planet\"}}").getAsJsonObject();
        c.savedProfiles.add(new TrailConfig.SavedProfile("My profile", c));
        MenuProfiles.apply(c, "personal", c.savedProfiles.getFirst(), true);
        var undo = MenuProfiles.snapshot(c);
        var next = new TrailConfig.SavedProfile("Another", new TrailConfig());
        next.enabled = false;
        next.renderRange = 98;
        next.trailCap = 10;
        MenuProfiles.apply(c, "another", next, true);
        assertFalse(c.enabled);
        assertEquals(98, c.renderRange);
        assertEquals(10, c.trailCap);
        c.favoriteProfiles.add("another");
        undo.run();
        assertTrue(c.enabled);
        assertEquals("personal", c.activeProfileId);
        assertFalse(MenuProfiles.modified(c));
        assertFalse(MenuProfiles.updated(c, c.savedProfiles.getFirst()));
        assertEquals("planet", c.advanced.getAsJsonObject("body").get("type").getAsString());
        assertArrayEquals(new int[]{42}, c.gradientStops);
        assertEquals(List.of("another"), c.favoriteProfiles);
    }

    @Test
    void palettesRestoreTheModeAndAllStopsEvenFromSolidOrRainbow() {
        var c = new TrailConfig();
        var gradient = new TrailConfig.SavedPreset("Gradient", 0xff0000, 0x0000ff, new int[]{0x00ff00}, "gradient");
        c.colorMode = "solid";
        MenuProfiles.applyPalette(c, gradient);
        assertEquals("gradient", c.colorMode);
        assertEquals(0x00ff00, c.gradientColor(.5));
        assertNotSame(gradient.gradientStops, c.gradientStops);
        int[] samples = MenuProfiles.swatches(gradient);
        assertEquals(gradient.startColor, samples[0]);
        assertEquals(gradient.endColor, samples[samples.length - 1]);
        assertTrue((samples[samples.length / 2] & 0x00ff00) > 0x00ef00);
        c.colorMode = "rainbow";
        var solid = new TrailConfig.SavedPreset("Solid", 123, 456, new int[0], "solid");
        MenuProfiles.applyPalette(c, solid);
        assertEquals("solid", c.colorMode);
        assertArrayEquals(new int[]{123}, MenuProfiles.swatches(solid));
        MenuProfiles.applyPalette(c, new TrailConfig.SavedPreset("Legacy", 1, 2));
        assertEquals("gradient", c.colorMode);
    }

    @Test
    void missingSourcesAndTooltipsUseFileNamesWithoutInternalIds() {
        assertEquals("lab_brush.json", MenuProfiles.fileName("4cdbc0bb5ea/profiles/lab_brush.json"));
        assertEquals("standard.json", MenuProfiles.fileName("profiles/standard.json"));
    }

    @Test
    void searchesLocalizedNamesPackNamesAndIdentifiers() {
        assertTrue(MenuProfiles.matches("  锦鲤 ", "溪中锦鲤与花瓣", "pack.zip"));
        assertTrue(MenuProfiles.matches("LAB", "笔锋拖尾", "demo-lab.zip"));
        assertTrue(MenuProfiles.matches("brush", "笔锋拖尾", "profiles/lab_brush.json"));
        assertFalse(MenuProfiles.matches("ink", "笔锋拖尾", "profiles/lab_brush.json"));
    }
}

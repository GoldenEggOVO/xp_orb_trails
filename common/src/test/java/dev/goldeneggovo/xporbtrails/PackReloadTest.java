package dev.goldeneggovo.xporbtrails;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class PackReloadTest {
    @TempDir Path config;

    private Path assets() {
        return config.resolve("xp_orb_trails");
    }

    private Path pack(String name, String id, String profile, int color, String descriptor) throws IOException {
        Path path = Files.createDirectories(assets().resolve("packs")).resolve(name);
        var bytes = new ByteArrayOutputStream();
        var image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, color);
        ImageIO.write(image, "png", bytes);
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            if (id != null) {
                zip.putNextEntry(new ZipEntry("pack.json"));
                zip.write(("{\"id\":\"" + id + "\"}").getBytes(StandardCharsets.UTF_8));
            }
            for (var entry : Map.of("profiles/spark.json", profile, "LICENSE.txt", "Author",
                    "orb/sprites/spark/sheet.json", descriptor, "orb/sprites/spark/NOTICE.txt", "Notice",
                    "orb/sprites/spark/private.txt", "Do not share").entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
            }
            zip.putNextEntry(new ZipEntry("orb/sprites/spark/sheet.png"));
            zip.write(bytes.toByteArray());
        }
        return path;
    }

    private static final String PROFILE = """
            {"version":1,"flightEffect":"sprite:orb/spark","width":0.14,
             "advanced":{"workshop":[{"type":"relief","sprite":"sprite:orb/spark"}]}}
            """;

    private static FileTrailStyles.Style spark() {
        return XpOrbTrailsClient.fileStyles().stream().filter(s -> "spark".equals(s.name())).findFirst().orElseThrow();
    }

    @Test void reloadReusesOnlyUnchangedArtwork() throws Exception {
        pack("foo.zip", null, PROFILE, 0xff112233, "{}");
        XpOrbTrailsClient.initialize(config);
        String id = spark().settings().flightEffect;
        var first = XpOrbTrailsClient.sprites().get(id);
        var loose = XpOrbTrailsClient.sprites().get("sprite:orb/luna-moth");
        var soft = XpOrbTrailsClient.effects().get("file:pickup/soft");
        pack("foo.zip", null, PROFILE.replace("0.14", "0.31"), 0xff112233, "{}");
        assertEquals(0, XpOrbTrailsClient.reloadFileStyles());
        assertEquals(0.31, spark().settings().width);
        assertSame(first, XpOrbTrailsClient.sprites().get(id));
        assertSame(loose, XpOrbTrailsClient.sprites().get("sprite:orb/luna-moth"));
        assertSame(soft, XpOrbTrailsClient.effects().get("file:pickup/soft"));
        pack("foo.zip", null, PROFILE, 0xff112233, "{\"fps\":4}");
        assertEquals(0, XpOrbTrailsClient.reloadFileStyles());
        var second = XpOrbTrailsClient.sprites().get(id);
        assertNotSame(first, second);
        pack("foo.zip", null, PROFILE, 0xff112234, "{\"fps\":4}");
        assertEquals(0, XpOrbTrailsClient.reloadFileStyles());
        assertNotSame(second, XpOrbTrailsClient.sprites().get(id));
    }

    @Test void bothPublishedArchivesReuseEveryAtlasOnProfileEdits() throws Exception {
        Path packs = Files.createDirectories(assets().resolve("packs"));
        Files.copy(EffectCollectionFixture.ARCHIVE, packs.resolve("collection.zip"));
        Path examples = Path.of(System.getProperty("xporb.spriteExamples", "../examples/2.0.0example/2.0.0example.zip"));
        Files.copy(examples, packs.resolve("sprites.zip"));
        XpOrbTrailsClient.initialize(config);
        var before = XpOrbTrailsClient.sprites();
        assertEquals(27, before.size());
        assertTrue(XpOrbTrailsClient.diagnostics().isEmpty(), () -> XpOrbTrailsClient.diagnostics().toString());
        Files.writeString(assets().resolve("profiles/standard.json"), "{\"version\":1,\"width\":0.28}");
        assertEquals(0, XpOrbTrailsClient.reloadFileStyles());
        before.forEach((id, sheet) -> assertSame(sheet, XpOrbTrailsClient.sprites().get(id), id));
    }

    @Test void retainsOnlyUntilRepairedOrRemoved() throws Exception {
        Path loose = Files.createDirectories(assets().resolve("profiles")).resolve("sample.json");
        Files.writeString(loose, "{\"version\":1,\"width\":0.32}");
        Path zip = pack("foo.zip", null, PROFILE, 0xff112233, "{}");
        XpOrbTrailsClient.initialize(config);
        pack("foo.zip", null, PROFILE.replace("0.14", "-1"), 0xff112233, "{}");
        Files.writeString(loose, "{");
        assertEquals(2, XpOrbTrailsClient.reloadFileStyles());
        assertEquals(0.14, spark().settings().width);
        assertTrue(spark().stale());
        assertTrue(PackDiagnostics.messages().stream().anyMatch(s -> s.contains("foo.zip") && s.contains("spark.json") && s.contains("width")));
        assertTrue(XpOrbTrailsClient.fileStyles().stream().anyMatch(s -> s.settings().width == 0.32));
        pack("foo.zip", null, PROFILE.replace("0.14", "0.21"), 0xff112233, "{}");
        Files.delete(loose);
        assertEquals(0, XpOrbTrailsClient.reloadFileStyles());
        assertEquals(0.21, spark().settings().width);
        assertFalse(spark().stale());
        assertTrue(PackDiagnostics.messages().isEmpty());
        assertFalse(XpOrbTrailsClient.fileStyles().stream().anyMatch(s -> "sample".equals(s.name())));
        Files.writeString(zip, "incomplete");
        assertEquals(1, XpOrbTrailsClient.reloadFileStyles());
        assertTrue(spark().stale());
        assertNotNull(XpOrbTrailsClient.sprites().get(spark().settings().flightEffect));
        Files.delete(zip);
        assertEquals(0, XpOrbTrailsClient.reloadFileStyles());
        assertFalse(XpOrbTrailsClient.fileStyles().stream().anyMatch(s -> "spark".equals(s.name())));
    }

    @Test void declaredIdSurvivesRename() throws Exception {
        Path zip = pack("v1.zip", "author.looks", PROFILE, 0xff112233, "{}");
        XpOrbTrailsClient.initialize(config);
        String id = spark().settings().flightEffect;
        Files.move(zip, zip.resolveSibling("v2.zip"));
        XpOrbTrailsClient.initialize(config);
        assertEquals(id, spark().settings().flightEffect);
    }

    @Test void relinkingTheActiveProfileKeepsItsStatusAndFavoriteWithoutOverwritingEdits() throws Exception {
        Path zip = pack("old.zip", null, PROFILE, 0xff112233, "{}");
        XpOrbTrailsClient.initialize(config);
        var c = XpOrbTrailsClient.CONFIG;
        MenuProfiles.apply(c, spark().source(), spark().settings(), false);
        c.favoriteProfiles.add(c.activeProfileId);
        Files.move(zip, zip.resolveSibling("renamed.zip"));
        XpOrbTrailsClient.reloadFileStyles();
        MenuProfiles.relink(c, PackReferences.choices(c).getFirst());
        assertEquals(spark().source(), c.activeProfileId);
        assertEquals(spark().source(), c.favoriteProfiles.getFirst());
        assertFalse(MenuProfiles.updated(c, spark().settings()));
        assertFalse(MenuProfiles.modified(c));
        c.width = .77;
        Files.move(zip.resolveSibling("renamed.zip"), zip);
        XpOrbTrailsClient.reloadFileStyles();
        MenuProfiles.relink(c, PackReferences.choices(c).getFirst());
        assertEquals(.77, c.width);
        assertTrue(MenuProfiles.modified(c));
    }

    @Test void renamedLegacyPackCanBeRelinkedAcrossPersonalProfilesWithoutAutomaticSubstitution() throws Exception {
        Path zip = pack("foo.zip", null, PROFILE, 0xff112233, "{}");
        XpOrbTrailsClient.initialize(config);
        var active = XpOrbTrailsClient.CONFIG;
        spark().settings().applyTo(active);
        active.savedProfiles.add(new TrailConfig.SavedProfile("My look", active));
        String old = active.flightEffect;
        XpOrbTrailsClient.saveConfig();
        Files.move(zip, zip.resolveSibling("bar.zip"));
        XpOrbTrailsClient.initialize(config);
        active = XpOrbTrailsClient.CONFIG;
        assertEquals(old, active.flightEffect);
        assertTrue(PackReferences.missing(active));
        assertTrue(XpOrbTrailsClient.diagnostics().stream().anyMatch(s -> s.contains("savedProfiles[0]") && s.contains("workshop[0].sprite")));
        var choices = PackReferences.choices(active);
        assertEquals(1, choices.size());
        assertTrue(choices.getFirst().label().contains("bar.zip"));
        choices.getFirst().apply(active);
        assertNotEquals(old, active.flightEffect);
        assertFalse(PackReferences.missing(active));
        assertFalse(PackReferences.missing(active.savedProfiles.getFirst()));
        assertTrue(XpOrbTrailsClient.diagnostics().isEmpty(), () -> XpOrbTrailsClient.diagnostics().toString());
        assertEquals(active.flightEffect, active.savedProfiles.getFirst().flightEffect);
        assertEquals(active.flightEffect, active.advanced.getAsJsonArray("workshop").get(0).getAsJsonObject().get("sprite").getAsString());
    }

    @Test void duplicateDeclaredIdsAreIsolatedUntilChosen() throws Exception {
        pack("one.zip", "example", PROFILE, 0xff112233, "{}");
        XpOrbTrailsClient.initialize(config);
        var active = XpOrbTrailsClient.CONFIG;
        spark().settings().applyTo(active);
        pack("two.zip", "example", PROFILE, 0xffabcdef, "{}");
        assertTrue(XpOrbTrailsClient.reloadFileStyles() > 0);
        assertNull(XpOrbTrailsClient.sprites().get(active.flightEffect));
        var choices = PackReferences.choices(active);
        assertEquals(2, choices.size());
        choices.stream().filter(c -> c.label().contains("two.zip")).findFirst().orElseThrow().apply(active);
        assertEquals(0xffabcdef, XpOrbTrailsClient.sprites().get(active.flightEffect).image().getRGB(0, 0));
        assertEquals("two.zip", PackReferences.source(active.flightEffect));
    }

    @Test void diagnosesReferencesWithFieldAndRoleWithoutSuppressingTheProfile() throws Exception {
        pack("foo.zip", null, """
                {"version":1,"trailSprite":"sprite:trail/absent","pickupFlashStyle":"file:pickup/absent",
                "advanced":{"body":{"type":"firefly","radiuss":1,"sprite":"sprite:pickup/collect-burst"},
                "workshop":[{"type":"directional","sprite":"sprite:orb/spark"}]}}
                """, 0xff112233, "{}");
        XpOrbTrailsClient.initialize(config);
        assertTrue(PackReferences.missing(spark().settings()));
        for (var part : new String[]{"trailSprite", "pickupFlashStyle", "advanced.body.radiuss", "sprite for orb", "multiple of 8"}) {
            assertTrue(PackDiagnostics.messages().stream().anyMatch(s ->
                    s.contains("foo.zip") && s.contains("spark.json") && s.contains(part)), part);
        }
    }

    @Test void exportsOnlyOneProfileAndCopiesOnlyAuthorizedDependenciesIntoAFreshInstallation() throws Exception {
        pack("author.zip", null, PROFILE, 0xff112233, "{}");
        XpOrbTrailsClient.initialize(config);
        var active = XpOrbTrailsClient.CONFIG;
        spark().settings().applyTo(active);
        active.gradientStops = new int[]{0x123456, 0xff0000};
        active.startColor = 7;
        active.enabled = false;
        active.crossSectionRadii = new double[]{.1, .2, .3};
        active.savedProfiles.add(new TrailConfig.SavedProfile("Private profile", active));
        String old = active.flightEffect;
        try (var zip = new ZipFile(PackExporter.export(assets(), active).toFile())) {
            assertEquals(3, zip.size());
            String profile = new String(zip.getInputStream(zip.getEntry("profiles/current.json")).readAllBytes(), StandardCharsets.UTF_8);
            assertFalse(profile.contains("Private profile"));
            assertFalse(profile.contains("\"enabled\""));
            assertFalse(profile.contains("trailCap"));
            assertFalse(profile.contains("renderRange"));
            assertTrue(profile.contains("#000007"));
            assertTrue(new String(zip.getInputStream(zip.getEntry("dependencies.json")).readAllBytes(), StandardCharsets.UTF_8).contains("author.zip"));
        }
        Path output = PackExporter.export(assets(), active, true);
        assertEquals(old, active.flightEffect);
        try (var zip = new ZipFile(output.toFile())) {
            assertNotNull(zip.getEntry("orb/sprites/spark/sheet.png"));
            assertNotNull(zip.getEntry("pickup/effects/soft.json"));
            assertTrue(zip.stream().anyMatch(e -> e.getName().endsWith("/NOTICE.txt")));
            assertTrue(zip.stream().anyMatch(e -> e.getName().endsWith("/LICENSE.txt")));
            assertFalse(zip.stream().anyMatch(e -> e.getName().endsWith("private.txt")));
        }
        Path fresh = config.resolve("fresh");
        Files.copy(output, Files.createDirectories(fresh.resolve("xp_orb_trails/packs")).resolve("shared.zip"));
        XpOrbTrailsClient.initialize(fresh);
        var settings = XpOrbTrailsClient.fileStyles().stream().filter(s -> "shared.zip".equals(s.pack())).findFirst().orElseThrow().settings();
        assertFalse(PackReferences.missing(settings));
        assertEquals(7, settings.startColor);
        assertArrayEquals(active.crossSectionRadii, settings.crossSectionRadii);
        assertArrayEquals(active.gradientStops, settings.gradientStops);
        assertEquals(0xff112233, XpOrbTrailsClient.sprites().get(settings.flightEffect).image().getRGB(0, 0));
        assertNotNull(XpOrbTrailsClient.effects().get(settings.pickupFlashStyle));
        assertTrue(XpOrbTrailsClient.CONFIG.savedProfiles.isEmpty());
        settings.applyTo(XpOrbTrailsClient.CONFIG);
        try (var zip = new ZipFile(PackExporter.export(fresh.resolve("xp_orb_trails"), XpOrbTrailsClient.CONFIG, true).toFile())) {
            assertTrue(zip.stream().anyMatch(e -> e.getName().endsWith("/NOTICE.txt")));
            assertTrue(zip.stream().anyMatch(e -> e.getName().endsWith("/LICENSE.txt")));
        }
    }

    @Test void sameNamedDependenciesKeepTheirOwnPixelsOnImport() throws Exception {
        pack("first.zip", null, PROFILE, 0xffff0000, "{}");
        pack("second.zip", null, PROFILE, 0xff00ff00, "{}");
        XpOrbTrailsClient.initialize(config);
        var active = XpOrbTrailsClient.CONFIG;
        spark().settings().applyTo(active);
        active.flightEffect = XpOrbTrailsClient.fileStyles().stream().filter(s -> "second.zip".equals(s.pack()))
                .findFirst().orElseThrow().settings().flightEffect;
        Path fresh = config.resolve("clean");
        Files.copy(PackExporter.export(assets(), active, true),
                Files.createDirectories(fresh.resolve("xp_orb_trails/packs")).resolve("mixed.zip"));
        XpOrbTrailsClient.initialize(fresh);
        var loaded = XpOrbTrailsClient.fileStyles().stream().filter(s -> "mixed.zip".equals(s.pack()))
                .findFirst().orElseThrow().settings();
        String relief = loaded.advanced.getAsJsonArray("workshop").get(0).getAsJsonObject().get("sprite").getAsString();
        assertEquals(0xff00ff00, XpOrbTrailsClient.sprites().get(loaded.flightEffect).image().getRGB(0, 0));
        assertEquals(0xffff0000, XpOrbTrailsClient.sprites().get(relief).image().getRGB(0, 0));
    }

    @Test void profileOnlyExportIsReadableWithoutCopyingAssets() throws Exception {
        XpOrbTrailsClient.initialize(config);
        XpOrbTrailsClient.CONFIG.width = 0.27;
        Path fresh = config.resolve("other");
        Files.copy(PackExporter.export(assets(), XpOrbTrailsClient.CONFIG),
                Files.createDirectories(fresh.resolve("xp_orb_trails/packs")).resolve("settings.zip"));
        XpOrbTrailsClient.initialize(fresh);
        var loaded = XpOrbTrailsClient.fileStyles().stream().filter(s -> "settings.zip".equals(s.pack()))
                .findFirst().orElseThrow().settings();
        assertEquals(0.27, loaded.width);
        assertEquals("file:pickup/soft", loaded.pickupFlashStyle);
        assertFalse(PackReferences.missing(loaded));
    }

    @Test void changedArtworkCannotBeSilentlyRedistributed() throws Exception {
        pack("foo.zip", null, PROFILE, 0xff112233, "{}");
        XpOrbTrailsClient.initialize(config);
        spark().settings().applyTo(XpOrbTrailsClient.CONFIG);
        pack("foo.zip", null, PROFILE, 0xffabcdef, "{}");
        assertThrows(IOException.class, () -> PackExporter.export(assets(), XpOrbTrailsClient.CONFIG, true));
        try (var files = Files.list(assets().resolve("exports"))) {
            assertEquals(0, files.count());
        }
    }

    @Test void profileLimitIsSharedAcrossArchivesAndIdentifiesSkippedEntries() throws Exception {
        for (int n = 0; n < 2; n++) {
            Path path = Files.createDirectories(assets().resolve("packs")).resolve(n + ".zip");
            try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
                for (int i = 0; i < 256; i++) {
                    zip.putNextEntry(new ZipEntry("profiles/" + i + ".json"));
                    zip.write("{\"version\":1}".getBytes(StandardCharsets.UTF_8));
                }
            }
        }
        XpOrbTrailsClient.initialize(config);
        assertEquals(512, XpOrbTrailsClient.fileStyles().size());
        assertTrue(PackDiagnostics.messages().stream().anyMatch(s -> s.contains("1.zip!") && s.contains("budget")));
    }
}

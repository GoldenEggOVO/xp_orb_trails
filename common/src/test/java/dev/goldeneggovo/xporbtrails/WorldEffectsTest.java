package dev.goldeneggovo.xporbtrails;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WorldEffectsTest {
    private static final long MS = 1_000_000L;
    private static final Vec3 CAMERA = new Vec3(0, 0, 5);

    private static OrbEffectOptions options(String json) {
        return new OrbEffectOptions(JsonParser.parseString(json).getAsJsonObject());
    }

    private static List<Integer> colors(EffectFrame frame) {
        var colors = new ArrayList<Integer>();
        var sink = (VertexConsumer) Proxy.newProxyInstance(WorldEffectsTest.class.getClassLoader(),
                new Class<?>[]{VertexConsumer.class}, (proxy, method, args) -> {
                    if (method.getName().equals("setColor")) colors.add((int) args[0]);
                    return proxy;
                });
        frame.draw(sink, CAMERA);
        return colors;
    }

    @Test
    void frozenPathOutlivesItsNodesAndItsExpiryParticlesKeepMovingOnlyOnce() {
        var cfg = new TrailConfig();
        cfg.lifetimeSeconds = .25;
        cfg.pickupFadeSeconds = 3;
        cfg.advanced.add("trail", JsonParser.parseString("""
                {"geometry":"ribbon","particles":{"birth":"expiry","lifetime":0.5,"scatter":0}}
                """));
        var trail = new TrailRenderer.Trail();
        trail.advancedState = AdvancedTrails.state(null, cfg);
        long now = 1000 * MS, lifetime = 250 * MS;
        for (int i = 0; i <= 4; i++)
            trail.append(new Vec3(i * .2, 0, 0), now + (i - 4) * 50 * MS, .22);
        var visible = trail.samples(new Vec3(.78, 0, 0));
        assertEquals(17, visible.size());
        trail.disappear(now, lifetime);
        for (long elapsed : new long[]{100, 210, 260, 260, 1200, 2850}) {
            long time = now + elapsed * MS;
            trail.disappear(time, lifetime);
            trail.expireAdvanced(time, lifetime, 123, cfg);
            assertSame(visible, trail.samples(null));
            assertEquals(now, trail.disappearedAt);
            var frame = new EffectFrame();
            trail.advancedState.appendParticles(frame, time, 1);
            if (elapsed == 260) assertEquals(5, frame.size());
            if (elapsed > 1000) assertEquals(0, frame.size());
        }
        assertTrue(trail.points.isEmpty());
        trail.resume();
        assertTrue(trail.samples(null).isEmpty());
    }

    @Test
    void pausedWorldKeepsOneTimestampAndZeroRemainsAnEventSentinel() {
        long before = TrailRenderer.effectNanos(.25f);
        assertTrue(before > 0);
        assertEquals(25 * MS, TrailRenderer.effectNanos(.75f) - before);
        assertEquals(before, TrailRenderer.effectNanos(.25f));
        assertEquals(50 * MS, TrailRenderer.effectNanos(2) - TrailRenderer.effectNanos(-1));
    }

    @Test
    void everyPlanetAndBothStrandsSurviveEvenWhenTheScenePoolFillsFirst() {
        var profile = EffectCollectionFixture.profile("workshop-observatory");
        var cfg = new TrailConfig();
        cfg.advanced = profile.getAsJsonObject("advanced");
        cfg.effectStrength = profile.get("effectStrength").getAsDouble();
        cfg.lifetimeSeconds = profile.get("lifetimeSeconds").getAsDouble();
        cfg.width = profile.get("width").getAsDouble();
        var planet = new OrbEffectOptions(cfg.advanced.getAsJsonObject("body"));
        var samples = new ArrayList<TrailRenderer.Sample>();
        for (int step = 0; step < 189; step++)
            samples.add(new TrailRenderer.Sample(new Vec3(step * .02, 0, 0), 0));
        for (int count : new int[]{1, 32, 96, 256}) {
            var frame = EffectFrame.world(cfg.effectStrength);
            for (int i = 0; i < count; i++) frame.reserve(i, count, 1, count, true, true);
            while (!frame.full()) frame.line(Vec3.ZERO, CAMERA, .1, -1);
            for (int i = 0; i < count; i++) {
                var body = frame.body(i);
                new OrbBodyMotion(planet, Vec3.ZERO, i).draw(body, Vec3.ZERO, .5);
                assertTrue(body.size() >= 20);
                assertEquals(frame.body(0).size(), body.size());
                int before = body.size();
                body.fallbackOrb(Vec3.ZERO, 2, 0);
                assertEquals(before, body.size());
            }
            for (int i = 0; i < count; i++) {
                var path = frame.trail(i);
                assertTrue(AdvancedTrails.append(path, samples, null, 0, i, 1, cfg));
                assertTrue(path.size() > 0);
                assertEquals(0, path.size() % 2);
                assertEquals(frame.trail(0).size(), path.size());
            }
            assertTrue(frame.size() <= EffectFrame.LIMIT);
            assertTrue(frame.body(count).full());
            if (count <= 32) {
                assertEquals(90, frame.body(0).size());
                assertEquals(160, frame.trail(0).size());
            }
        }
    }

    @Test
    void morphKeepsCompleteRingsWhenTheSameFrameAlsoHasAnExpensiveBody() {
        var profile = EffectCollectionFixture.profile("lab-morph");
        var o = new OrbEffectOptions(profile.getAsJsonObject("advanced").getAsJsonArray("workshop").get(0).getAsJsonObject());
        var cfg = new TrailConfig();
        cfg.crossSectionSides = profile.get("crossSectionSides").getAsInt();
        var motion = new MotionWorkshopPath();
        for (int i = 0; i <= 32; i++)
            motion.sample(new Vec3(i * .14, 0, 0), i, OrbEffectOptions.EMPTY, OrbEffectOptions.EMPTY, 40);
        for (int count : new int[]{1, 32, 96, 256}) {
            var frame = EffectFrame.world(1);
            for (int i = 0; i < count; i++) {
                frame.reserve(i, count, 1, count, true, true);
                var path = frame.trail(i);
                motion.drawMorph(path, o, cfg, 32, null);
                assertTrue(path.size() > 0);
                assertEquals(0, path.size() % cfg.crossSectionSides);
            }
            assertTrue(frame.size() <= EffectFrame.LIMIT);
        }
    }

    @Test
    void inkOpacityMatchesTheWorldStrength() {
        var workshop = EffectCollectionFixture.profile("lab-ink").getAsJsonObject("advanced").getAsJsonArray("workshop");
        var ink = new EventParticles.Engine(ParticleGraph.read(workshop.get(0).getAsJsonObject()));
        ink.emitRoot(Vec3.ZERO, 1, 123, (a, b, fluids) -> null);
        var frame = EffectFrame.world(.5);
        ink.draw(frame, CAMERA, 100, .5f);
        assertTrue(frame.size() > 0);
        assertTrue(colors(frame).stream().allMatch(color -> color >>> 24 == 128));
    }

    @Test
    void worldIntensityIsAppliedOnceToBodySceneAndTrail() {
        for (double strength : new double[]{.005, .5, 1, 2}) {
            var frame = EffectFrame.world(strength);
            frame.reserve(1, 1, 1, 1, true, true);
            var planet = options("{\"type\":\"planet\"}");
            new OrbBodyMotion(planet, Vec3.ZERO, 1).draw(frame.body(1), Vec3.ZERO, .5);
            frame.line(Vec3.ZERO, new Vec3(1, 0, 0), .1, 0x80eeccaa);
            var cfg = new TrailConfig();
            cfg.effectStrength = strength;
            cfg.advanced.add("trail", JsonParser.parseString("{\"geometry\":\"ribbon\"}"));
            var samples = List.of(new TrailRenderer.Sample(Vec3.ZERO, 0), new TrailRenderer.Sample(CAMERA, 0));
            AdvancedTrails.append(frame.trail(1), samples, null, 0, 0, 1, cfg);
            var actual = colors(frame);
            assertEquals(Math.min(255, Math.round(255 * strength)), actual.getFirst() >>> 24);
            assertEquals(Math.min(255, (int) (255 * strength)), actual.get(88 * 4) >>> 24);
            assertEquals(Math.min(255, Math.round(128 * strength)), actual.getLast() >>> 24);
        }
    }

    @Test
    void aMissingOrOversizedBodyGetsOneFallbackInsideItsOwnSlot() {
        var frame = EffectFrame.world(.005);
        frame.reserve(7, 256, 1, 256, true, true);
        var body = frame.body(7);
        body.fallbackOrb(Vec3.ZERO, 1, 1);
        body.fallbackOrb(Vec3.ZERO, 1, 1);
        assertEquals(1, frame.size());
        assertTrue(frame.body(8).full());
    }

    @Test
    void missingWorkshopAssetsAndUntrackedReplacementsFallBackWhileExplicitHidingStaysHidden(@TempDir Path directory)
            throws Exception {
        var previous = XpOrbTrailsClient.CONFIG;
        try {
            var solo = Files.createDirectories(directory.resolve("xp_orb_trails/orb/sprites/solo"));
            ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB), "PNG", solo.resolve("sheet.png").toFile());
            XpOrbTrailsClient.initialize(directory);
            var cfg = new TrailConfig();
            XpOrbTrailsClient.CONFIG = cfg;
            cfg.showVanillaOrb = false;
            var tracked = new TrailRenderer.Trail();
            assertFalse(TrailRenderer.needsVanillaFallback(null));
            assertFalse(TrailRenderer.needsVanillaFallback(tracked));
            for (var type : List.of("directional", "relief")) {
                cfg.advanced.add("workshop", JsonParser.parseString(
                        "[{\"type\":\"" + type + "\",\"sprite\":\"sprite:orb/missing-asset\"}]"));
                assertTrue(TrailRenderer.needsVanillaFallback(tracked));
                assertTrue(TrailRenderer.needsVanillaFallback(null));
            }
            assertEquals(1, XpOrbTrailsClient.sprite(AssetRole.ORB, "sprite:orb/solo").frameCount());
            cfg.advanced.add("workshop", JsonParser.parseString("[{\"type\":\"directional\",\"sprite\":\"sprite:orb/solo\"}]"));
            assertTrue(TrailRenderer.needsVanillaFallback(tracked));
            cfg.advanced.add("workshop", JsonParser.parseString("[{\"type\":\"directional\",\"sprite\":\"sprite:orb/luna-moth\"}]"));
            assertFalse(TrailRenderer.needsVanillaFallback(tracked));
            cfg.advanced = EffectCollectionFixture.profile("lab-rig").getAsJsonObject("advanced");
            assertTrue(TrailRenderer.needsVanillaFallback(null));
            assertFalse(TrailRenderer.needsVanillaFallback(tracked));
            assertTrue(tracked.needsBody);
            cfg.advanced.remove("workshop");
            cfg.advanced.add("body", JsonParser.parseString("{\"type\":\"planet\"}"));
            assertTrue(TrailRenderer.needsVanillaFallback(null));
            assertFalse(TrailRenderer.needsVanillaFallback(tracked));
        } finally {
            Workshop.clear();
            XpOrbTrailsClient.CONFIG = previous;
        }
    }

    @Test
    void brushAndMorphUseTheSelectedColorModeUnlessTheAuthorOverridesIt() {
        var path = new MotionWorkshopPath();
        for (int i = 0; i <= 8; i++)
            path.sample(new Vec3(.25 * i, 0, 0), i, OrbEffectOptions.EMPTY, OrbEffectOptions.EMPTY, 40);
        var cfg = new TrailConfig();
        cfg.startColor = 0xff0000;
        cfg.endColor = 0x0000ff;
        cfg.gradientStops = new int[]{0x00ff00};
        for (boolean morph : List.of(false, true)) {
            var settings = options("{}");
            cfg.colorMode = "solid";
            assertTrue(paint(path, cfg, morph, settings, 8).stream().allMatch(c -> c == cfg.startColor));
            cfg.colorMode = "gradient";
            var gradient = paint(path, cfg, morph, settings, 8);
            assertTrue(gradient.contains(0x00ff00));
            assertTrue(gradient.contains(cfg.endColor));
            cfg.colorMode = "rainbow";
            assertNotEquals(paint(path, cfg, morph, settings, 8), paint(path, cfg, morph, settings, 18));
            var fixed = options("{\"color\":\"#85C72F\"}");
            assertTrue(paint(path, cfg, morph, fixed, 18).stream().allMatch(c -> c == 0x85c72f));
        }
    }

    private static List<Integer> paint(MotionWorkshopPath path, TrailConfig cfg, boolean morph, OrbEffectOptions options, int tick) {
        var frame = new EffectFrame();
        if (morph) path.drawMorph(frame, options, cfg, tick, null);
        else path.drawBrush(frame, options, cfg, tick, null);
        assertTrue(frame.size() > 0);
        return colors(frame).stream().map(c -> c & 0xffffff).toList();
    }

    @Test
    void aFullFrameCannotSuppressTheOrdinaryFallbackOrCutAStrandInHalf() {
        var cfg = new TrailConfig();
        cfg.advanced.add("trail", JsonParser.parseString("{\"geometry\":\"ribbon\",\"strands\":[{},{}]}"));
        var frame = new EffectFrame();
        for (int i = 0; i < 16383; i++) frame.line(Vec3.ZERO, CAMERA, .1, -1);
        var path = List.of(new TrailRenderer.Sample(Vec3.ZERO, 0), new TrailRenderer.Sample(CAMERA, 0));
        assertFalse(AdvancedTrails.append(frame, path, null, 0, 0, 1, cfg));
        assertEquals(16383, frame.size());
    }
}

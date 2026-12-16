package dev.goldeneggovo.xporbtrails;

import com.google.gson.JsonParser;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MenuEffectsTest {
    private static TrailConfig config(String json) {
        var c = new TrailConfig();
        c.advanced = JsonParser.parseString(json).getAsJsonObject();
        return c;
    }

    @Test
    void noneOnlyDisablesTheExtraFlash() {
        var c = config("""
                {"workshop":[{"type":"ink"}]}
                """);
        c.pickupFlashStyle = "none";
        var effects = new MenuEffects(c);
        assertEquals(List.of("ink"), effects.pickup());
        assertFalse(effects.extraFlash(c));
        c.pickupFlashStyle = "file:pickup/star";
        assertTrue(effects.extraFlash(c));
        c.pickupFlashStyle = "none";
        assertTrue(c.pickupFlash);
        assertEquals(List.of("ink"), effects.pickup());
    }

    @Test
    void flightEmittersDoNotClaimPickupOrPathSliders() {
        var c = config("""
                {"workshop":[{"type":"events","trigger":"flight"}],
                 "trail":{"geometry":"particles","particles":{"birth":"distance"}}}
                """);
        var effects = new MenuEffects(c);
        assertTrue(effects.pickup().isEmpty());
        assertEquals(List.of("events"), effects.worldOnly());
        assertFalse(effects.width());
        assertFalse(effects.followsPath());
        assertFalse(effects.sharedColors());
    }

    @Test
    void brushAndMorphUseOnlyEffectiveControlsAndKeepUnrelatedEffects() {
        var c = config("""
                {"workshop":[{"type":"brush","width":0.2,"color":"#ff0000"},{"type":"ink"},{"type":"hoops"}]}
                """);
        var effects = new MenuEffects(c);
        assertTrue(effects.replacesTrail());
        assertFalse(effects.width());
        assertFalse(effects.sharedColors());
        assertFalse(effects.morph());
        assertEquals(List.of("ink", "hoops"), effects.worldOnly());
        MenuEffects.ordinary(c);
        assertFalse(new MenuEffects(c).replacesTrail());
        assertEquals(List.of("ink", "hoops"), new MenuEffects(c).worldOnly());
        var morph = new MenuEffects(config("""
                {"workshop":[{"type":"morph"}]}
                """));
        assertTrue(morph.width());
        assertTrue(morph.morph());
        assertTrue(morph.sharedColors());
        assertTrue(morph.worldOnly().isEmpty());
    }

    @Test
    void advancedRibbonsUseBaseWidthButRespectAuthoredCurves() {
        var c = config("""
                {"trail":{"geometry":"ribbon","widthCurve":[[0,0],[1,1]],"colorCurve":[[0,"#ffffff"]]},
                 "scene":[{"type":"stars"}],"optics":{"type":"heat"}}
                """);
        var effects = new MenuEffects(c);
        assertTrue(effects.replacesTrail());
        assertTrue(effects.width());
        assertFalse(effects.widthShape());
        assertFalse(effects.sharedColors());
        assertEquals(List.of("scene", "optics"), effects.worldOnly());
        MenuEffects.ordinary(c);
        assertFalse(c.advanced.has("trail"));
        assertTrue(c.advanced.has("scene"));
        assertTrue(c.advanced.has("optics"));
    }

    @Test
    void previewReusesBrushAndMorphGeometryAcrossReplay() {
        for (String type : List.of("brush", "morph")) {
            var c = config("{\"workshop\":[{\"type\":\"" + type + "\"}]}");
            c.crossSectionSides = 8;
            var preview = new AdvancedTrailPreview();
            var frame = new EffectFrame();
            preview.append(frame, c, t -> new Vec3(t * 3, 0, 0), 2, 1, 4, 1);
            assertEquals(type.equals("brush") ? 20 : 160, frame.size());
            var replay = new EffectFrame();
            preview.append(replay, c, t -> new Vec3(t * 3, 0, 0), 3, .5, 4, 1);
            assertEquals(frame.size() / 2, replay.size());
        }
    }

    @Test
    void shortTrailsStayVisibleThroughAnIndependentLongFade() {
        for (String module : List.of("\"trail\":{\"geometry\":\"ribbon\"}",
                "\"workshop\":[{\"type\":\"brush\"}]", "\"workshop\":[{\"type\":\"morph\"}]")) {
            var c = config("{" + module + "}");
            c.lifetimeSeconds = .25;
            c.pickupFadeSeconds = 3;
            var preview = new AdvancedTrailPreview();
            var atPickup = new EffectFrame();
            // Hold opacity constant so alpha rounding at the faint end cannot change the visible face count.
            preview.append(atPickup, c, t -> new Vec3(t * 8, 0, 0), 1, 1, 1, .5);
            assertTrue(atPickup.size() > 0, module);
            var duringFade = new EffectFrame();
            preview.append(duringFade, c, t -> new Vec3(t * 8, 0, 0), 1, 2.5, 1, .5);
            assertEquals(atPickup.size(), duringFade.size(), module);
            var afterFade = new EffectFrame();
            preview.append(afterFade, c, t -> new Vec3(t * 8, 0, 0), 1, 4, 1, 0);
            assertEquals(0, afterFade.size(), module);
        }
    }
}

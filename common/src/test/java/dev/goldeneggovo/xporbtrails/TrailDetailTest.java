package dev.goldeneggovo.xporbtrails;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TrailDetailTest {
    @Test
    void interpolationFadeUsesTheCurrentAgeAndLifetimeForEveryTrail() {
        var samples = List.of(new TrailRenderer.Sample(Vec3.ZERO, 0),
                new TrailRenderer.Sample(new Vec3(1, 0, 0), 200));
        var config = new TrailConfig();
        for (long lifetime : new long[]{500, 1000, 125, 500}) {
            for (long now : new long[]{0, 250, 250, 501, 1500}) {
                var alpha = new ArrayList<Integer>();
                TrailRenderer.emitStyledTube((x, y, z, color) -> alpha.add(color >>> 24),
                        samples, new Vec3(0, 0, 2), now, lifetime, config, 1, -1, false,
                        new double[96], new double[96]);
                int tail = (int) (255 * Math.pow(1 - TrailEffects.smooth((double) now / lifetime), .72) * .18);
                int head = (int) (255 * Math.pow(1 - TrailEffects.smooth((now - 200.0) / lifetime), .72));
                assertEquals(List.of(tail, head, head, tail), alpha);
            }
        }
    }

    private static List<TrailRenderer.Sample> path(double z, boolean bend) {
        var samples = new ArrayList<TrailRenderer.Sample>();
        for (int i = 0; i <= 508; i++) {
            double y = bend && i == 4 ? 1 : 0;
            samples.add(new TrailRenderer.Sample(new Vec3(i * .05, y, z), 0));
        }
        return samples;
    }

    @Test
    void distantThinPathsUseLessDetailButKeepNearSegmentsAndSharpBends() {
        var detail = new TrailDetail();
        var near = path(2, false);
        var far = path(50, false);
        int close = detail.measure(near, Vec3.ZERO, 600, .1);
        int distant = detail.measure(far, Vec3.ZERO, 600, .1);
        assertTrue(close > distant);
        assertTrue(detail.measure(path(50, true), Vec3.ZERO, 600, .1) > distant);
        assertEquals(close, detail.measure(near, near.getFirst().position(), 600, .1));
        assertEquals(0, TrailDetail.distanceSquared(Vec3.ZERO, new Vec3(-40, 0, 0), new Vec3(40, 0, 0)));
    }

    @Test
    void aCrossingPathStaysVisibleEvenWhenBothEndpointsLeaveTheRange() {
        var cfg = new TrailConfig();
        cfg.renderRange = 4;
        var trail = new TrailRenderer.Trail();
        trail.append(new Vec3(-8, 0, 0), 1, 1);
        trail.append(new Vec3(8, 0, 0), 2, 1);
        assertTrue(trail.pathInRange(Vec3.ZERO, cfg));
        trail.disappear(3, 10);
        trail.expireBefore(100);
        assertTrue(trail.pathInRange(Vec3.ZERO, cfg));
        assertFalse(trail.pathInRange(new Vec3(0, 0, 10), cfg));
    }

    @Test
    void cameraMotionInsideAThresholdBandDoesNotSwitchLevelsEveryFrame() {
        var detail = new TrailDetail();
        var samples = path(10, false);
        int high = detail.measure(samples, Vec3.ZERO, 1200, .1);
        assertEquals(high, detail.measure(samples, Vec3.ZERO, 790, .1));
        int medium = detail.measure(samples, Vec3.ZERO, 550, .1);
        assertTrue(high > medium);
        assertEquals(medium, detail.measure(samples, Vec3.ZERO, 810, .1));
        assertEquals(high, detail.measure(samples, Vec3.ZERO, 1200, .1));
    }

    @Test
    void billboardsMatchTheReferenceOrientationAtReversalsAndAlongTheLineOfSight() {
        var cfg = new TrailConfig();
        cfg.width = .2;
        cfg.tailWidthScale = cfg.middleWidthScale = cfg.headWidthScale = 1;
        var path = List.of(new TrailRenderer.Sample(new Vec3(0, 0, -1), 0),
                new TrailRenderer.Sample(Vec3.ZERO, 0), new TrailRenderer.Sample(new Vec3(.1, .2, .3), 0),
                new TrailRenderer.Sample(Vec3.ZERO, 0), new TrailRenderer.Sample(Vec3.ZERO, 0),
                new TrailRenderer.Sample(Vec3.Y_AXIS, 0), new TrailRenderer.Sample(Vec3.X_AXIS, 0));
        for (var camera : List.of(Vec3.ZERO, new Vec3(0, 0, 1), new Vec3(.2, 1, 1))) {
            var vertices = new ArrayList<Vec3>();
            TrailRenderer.emitStyledTube((x, y, z, c) -> vertices.add(new Vec3(x, y, z)), path, camera, 0, 1,
                    cfg, 1, -1, false, new double[6], new double[6]);
            Vec3 side = null;
            for (int i = 0; i < path.size(); i++) {
                Vec3 center = path.get(i).position();
                side = TrailRenderer.billboardRight(TrailRenderer.tangent(path, i), camera.subtract(center), side);
                var expected = center.add(side.scale(.1)).subtract(camera);
                assertEquals(0, expected.distanceTo(vertices.get(i == 0 ? 0 : (i - 1) * 4 + 1)), 1e-6);
            }
        }
    }

    @Test
    void boundedMeshesKeepTheFullCustomOutlineAndReachBothEndpoints() {
        var config = new TrailConfig();
        config.crossSectionRadii = new double[32];
        for (int i = 0; i < 32; i++) config.crossSectionRadii[i] = i % 2 == 0 ? 1 : .25;
        var samples = path(4, false);
        var detail = new TrailDetail();
        int weight = detail.measure(samples, Vec3.ZERO, 600, config.width);
        for (int count : new int[]{1, 32, 96, 256}) {
            int spans = detail.segments(508, 32, count, count * weight);
            int[] vertices = {0};
            float[] bounds = {Float.MAX_VALUE, -Float.MAX_VALUE};
            TrailRenderer.emitStyledTube((x, y, z, color) -> {
                vertices[0]++;
                bounds[0] = Math.min(bounds[0], x);
                bounds[1] = Math.max(bounds[1], x);
            }, samples, Vec3.ZERO, 0, 1_000_000_000L, config, 1, -1, false, new double[96], new double[96], spans);
            assertEquals(spans * 32 * 4, vertices[0]);
            assertTrue(vertices[0] * count <= TrailDetail.MAX_QUADS * 4);
            assertEquals(0, bounds[0], 1e-5);
            assertEquals(25.4, bounds[1], 1e-5);
            if (count == 1) assertEquals(65_024, vertices[0]);
        }
    }
}

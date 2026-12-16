package dev.goldeneggovo.xporbtrails;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OpticsCullingTest {
    @Test void onlyRejectsFullyOffscreenSourcesAndKeepsNearPlaneIntersections() {
        var clip = new Matrix4f().perspective((float) Math.PI / 2, 1, 0.05f, 96);
        var camera = new Vec3(100, 64, 200);
        assertFalse(SceneOptics.visible(clip, camera, camera.add(0, 0, 8), 2));
        assertFalse(SceneOptics.visible(clip, camera, camera.add(15, 0, -5), 1));
        assertTrue(SceneOptics.visible(clip, camera, camera.add(0, 0, -5), 1));
        assertTrue(SceneOptics.visible(clip, camera, camera.add(5.3, 0, -5), 1));
        assertTrue(SceneOptics.visible(clip, camera, camera.add(0, 0, .1), 2));
    }
}

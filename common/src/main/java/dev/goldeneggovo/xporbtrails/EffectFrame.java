package dev.goldeneggovo.xporbtrails;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A bounded set of world-space primitives, published after extraction. */
class EffectFrame {
    static final int LIMIT = 16_384;
    private static final EffectFrame NONE = new EffectFrame(0, 1);
    private final List<Primitive> items = new ArrayList<>();
    private final double strength;
    private int limit;
    private record Layers(EffectFrame body, EffectFrame trail) {}
    private Map<Integer, Layers> layers;

    EffectFrame() {
        this(LIMIT, 1);
    }

    private EffectFrame(int limit, double strength) {
        this.limit = limit;
        this.strength = strength;
    }

    static EffectFrame world(double strength) {
        var frame = new EffectFrame(LIMIT, strength);
        frame.layers = new LinkedHashMap<>();
        return frame;
    }

    // Retain a shared pool for pickups and scene effects. Every tracked orb gets a floor
    // before distributing the remaining detail by distance, independent of submission order.
    void reserve(int id, int count, double weight, double totalWeight, boolean body, boolean trail) {
        int floor = 48;
        int share = floor + (int) ((LIMIT * 7 / 8 - count * floor) * weight / totalWeight);
        int bodyLimit = body ? (trail ? share / 2 : share) : 0;
        int trailLimit = trail ? share - bodyLimit : 0;
        limit -= bodyLimit + trailLimit;
        // Advanced trail and workshop path opacity already includes the selected strength.
        layers.put(id, new Layers(body ? new EffectFrame(bodyLimit, strength) : NONE,
                trail ? new EffectFrame(trailLimit, 1) : NONE));
    }

    EffectFrame body(int id) {
        if (layers == null) return this;
        var layer = layers.get(id);
        return layer == null ? NONE : layer.body;
    }

    EffectFrame trail(int id) {
        if (layers == null) return this;
        var layer = layers.get(id);
        return layer == null ? NONE : layer.trail;
    }

    static int scaled(int argb, double strength) {
        int alpha = Math.clamp((int) Math.round((argb >>> 24) * strength), 0, 255);
        return (alpha << 24) | (argb & 0xffffff);
    }

    private interface Primitive {
        void draw(VertexConsumer out, Vec3 camera);
    }

    int size() {
        int count = items.size();
        if (layers != null)
            for (var layer : layers.values()) count += layer.body.items.size() + layer.trail.items.size();
        return count;
    }

    int remaining() {
        return limit - items.size();
    }

    boolean full() {
        return items.size() >= limit;
    }

    void line(Vec3 a, Vec3 b, double width, int color) {
        int argb = scaled(color, strength);
        if (full() || width <= 0 || argb >>> 24 == 0) return;
        items.add(
                (out, camera) -> {
                    Vec3 tangent = b.subtract(a);
                    if (tangent.lengthSqr() < 1e-15) return;
                    Vec3 side = tangent.cross(camera.subtract(a));
                    if (side.lengthSqr() < 1e-14)
                        side = tangent.cross(Math.abs(tangent.normalize().y) < .9 ? UP : EAST);
                    side = side.normalize().scale(width * .5);
                    vertices(
                            out,
                            camera,
                            a.add(side),
                            a.subtract(side),
                            b.subtract(side),
                            b.add(side),
                            argb);
                });
    }

    void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {
        int argb = scaled(color, strength);
        if (!full() && argb >>> 24 != 0)
            items.add((out, camera) -> vertices(out, camera, a, b, c, d, argb));
    }

    void sprite(SpriteSheet sheet, Vec3 center, double size, double ageSeconds, int argb) {
        sprite(sheet, center, size, ageSeconds, argb, 0);
    }

    void sprite(
            SpriteSheet sheet,
            Vec3 center,
            double size,
            double ageSeconds,
            int argb,
            double rotationRadians) {
        if (full() || sheet == null || size <= 0 || argb >>> 24 == 0) return;
        SpriteSheet.Frame frame = sheet.frameAt(ageSeconds, sheet.loop());
        spriteFrame(sheet, frame, center, size, argb, rotationRadians);
    }

    void spriteFrame(SpriteSheet sheet, SpriteSheet.Frame frame, Vec3 center, double size,
                     int color, double rotationRadians) {
        int argb = scaled(color, strength);
        if (!full() && frame != null && size > 0 && argb >>> 24 != 0)
            items.add(
                    (out, camera) ->
                            SpriteRenderer.worldTinted(
                                    sheet, frame, center, camera, size, argb, rotationRadians));
    }

    void decal(SpriteSheet sheet, SpriteSheet.Frame frame, Vec3 center, Vec3 normal, double size, int argb) {
        int color = scaled(argb, strength);
        if (frame == null || full() || size <= 0 || color >>> 24 == 0) return;
        var right = OrbEffectOptions.perpendicular(normal).scale(size * .5);
        var up = normal.cross(right).scale((double)frame.height() / frame.width());
        items.add((out, camera) -> SpriteRenderer.decal(sheet, frame, center.subtract(camera), right, up, color));
    }

    void fallbackOrb(Vec3 position, int icon, double age) {
        if (!items.isEmpty() || full()) return;
        var center = position.add(0, .1, 0);
        int rgb = FixedStampHistory.vanillaTint(age);
        items.add((out, camera) -> SpriteRenderer.worldOrb(icon, rgb, center, camera, .30, 128.0 / 255));
    }

    void draw(VertexConsumer out, Vec3 camera) {
        if (layers != null) for (var layer : layers.values()) {
            layer.body.draw(out, camera);
            layer.trail.draw(out, camera);
        }
        for (var item : items) item.draw(out, camera);
    }

    private static final Vec3 UP = new Vec3(0, 1, 0), EAST = new Vec3(1, 0, 0);

    private static void vertices(
            VertexConsumer out, Vec3 camera, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int argb) {
        vertex(out, camera, a, argb);
        vertex(out, camera, b, argb);
        vertex(out, camera, c, argb);
        vertex(out, camera, d, argb);
    }

    private static void vertex(VertexConsumer out, Vec3 camera, Vec3 at, int color) {
        out.addVertex(
                        (float) (at.x - camera.x),
                        (float) (at.y - camera.y),
                        (float) (at.z - camera.z))
                .setColor(color);
    }
}

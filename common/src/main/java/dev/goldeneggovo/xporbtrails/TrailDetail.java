package dev.goldeneggovo.xporbtrails;

import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Select longitudinal detail without changing a tube's cross section. */
final class TrailDetail {
    // Enough for 256 full 508-segment billboards. More expensive tubes share the same ceiling.
    static final int MAX_QUADS = 131_072;
    private int weight = 4;

    int measure(List<TrailRenderer.Sample> samples, Vec3 camera, double pixelsPerBlock, double width) {
        double nearest = Double.POSITIVE_INFINITY;
        double deviation = 0;
        Vec3 previous = samples.getFirst().position();
        for (int i = 1; i < samples.size(); i++) {
            Vec3 p = samples.get(i).position();
            nearest = Math.min(nearest, distanceSquared(camera, previous, p));
            // A straight, narrow span can lose intermediate rings. Preserve a visible bend.
            if (i >= 4 && i % 4 == 0 && i + 4 < samples.size()) {
                deviation = Math.max(deviation, distanceSquared(p, samples.get(i - 4).position(),
                        samples.get(i + 4).position()));
            }
            previous = p;
        }
        double pixels = Math.max(width, Math.sqrt(deviation)) * pixelsPerBlock / Math.sqrt(Math.max(.01, nearest));
        // Separate thresholds on entry and exit prevent rapid toggling at a boundary.
        if (pixels >= (weight == 4 ? 7 : 9)) weight = 4;
        else if (pixels <= (weight == 1 ? 4 : 3)) weight = 1;
        else weight = 2;
        return weight;
    }

    int segments(int spans, int sides, int count, int totalWeight) {
        if (spans <= 0) return 0;
        int minimum = 8;
        int available = minimum + (MAX_QUADS / sides - count * minimum) * weight / totalWeight;
        int desired = Math.max(minimum, Math.ceilDiv(spans * weight, 4));
        return Math.min(spans, Math.min(available, desired));
    }

    static double distanceSquared(Vec3 camera, Vec3 start, Vec3 end) {
        double x = camera.x - start.x, y = camera.y - start.y, z = camera.z - start.z;
        double dx = end.x - start.x, dy = end.y - start.y, dz = end.z - start.z;
        double lengthSq = dx * dx + dy * dy + dz * dz;
        double t = lengthSq == 0 ? 0 : Math.clamp((x * dx + y * dy + z * dz) / lengthSq, 0, 1);
        x -= t * dx;
        y -= t * dy;
        z -= t * dz;
        return x * x + y * y + z * z;
    }
}

package dev.goldeneggovo.xporbtrails;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;

/** Reusable, camera-relative buffer for mixing untextured and textured alpha quads. */
final class TranslucentQuads implements VertexConsumer {
    private static final int MAX_RUNS = 256;
    private int count;
    private int material;
    private float[] xyzuv = new float[5 * 1024];
    private int[] colors = new int[1024];
    private int[] materials = new int[256];
    private long[] order = new long[256];

    interface Run {
        void draw(int material, int start, int end);
    }

    void reset() { count = material = 0; }
    boolean empty() { return count == 0; }
    void material(int value) { material = value; }

    public VertexConsumer addVertex(float x, float y, float z) {
        if (count == colors.length) {
            xyzuv = Arrays.copyOf(xyzuv, xyzuv.length * 2);
            colors = Arrays.copyOf(colors, colors.length * 2);
            materials = Arrays.copyOf(materials, materials.length * 2);
            order = Arrays.copyOf(order, order.length * 2);
        }
        int p = count * 5;
        xyzuv[p] = x;
        xyzuv[p + 1] = y;
        xyzuv[p + 2] = z;
        xyzuv[p + 3] = xyzuv[p + 4] = 0;
        materials[count++ / 4] = material;
        return this;
    }

    public VertexConsumer setColor(int color) {
        colors[count - 1] = color;
        return this;
    }

    public VertexConsumer setColor(int r, int g, int b, int a) {
        return setColor((a << 24) | (r << 16) | (g << 8) | b);
    }

    public VertexConsumer setUv(float u, float v) {
        xyzuv[count * 5 - 2] = u;
        xyzuv[count * 5 - 1] = v;
        return this;
    }

    public VertexConsumer setUv1(int u, int v) { return this; }
    public VertexConsumer setUv2(int u, int v) { return this; }
    public VertexConsumer setUv3(float u, float v) { return this; }
    public VertexConsumer setNormal(float x, float y, float z) { return this; }
    public VertexConsumer setLineWidth(float width) { return this; }

    void visit(int materialCount, Run visitor) {
        int quads = count / 4;
        for (int i = 0; i < quads; i++) {
            int p = i * 20;
            float x = xyzuv[p] + xyzuv[p + 10], y = xyzuv[p + 1] + xyzuv[p + 11], z = xyzuv[p + 2] + xyzuv[p + 12];
            order[i] = ((long) -Float.floatToIntBits(x * x + y * y + z * z) << 32) | i;
        }
        Arrays.sort(order, 0, quads);
        int runs = 0;
        for (int i = 0; i < quads; i++) {
            if (i == 0 || materialAt(i) != materialAt(i - 1)) runs++;
        }
        if (runs > MAX_RUNS) {
            // A close swarm can alternate textures every quad. Group only within depth bands.
            int bands = Math.max(1, MAX_RUNS / materialCount);
            for (int i = 0; i < quads; i++) {
                int band = (int) ((long) i * bands / quads);
                order[i] = ((long) (band * materialCount + materialAt(i)) << 32) | (int) order[i];
            }
            it.unimi.dsi.fastutil.longs.LongArrays.stableSort(order, 0, quads,
                    (left, right) -> Long.compare(left >> 32, right >> 32));
        }
        for (int i = 0, end; i < quads; i = end) {
            int id = materialAt(i);
            end = i + 1;
            while (end < quads && materialAt(end) == id) end++;
            visitor.draw(id, i, end);
        }
    }

    private int materialAt(int i) { return materials[(int) order[i]]; }

    void emit(VertexConsumer out, int start, int end) {
        for (int i = start; i < end; i++) {
            int first = (int) order[i] * 4;
            for (int v = first; v < first + 4; v++) {
                int p = v * 5;
                out.addVertex(xyzuv[p], xyzuv[p + 1], xyzuv[p + 2])
                        .setUv(xyzuv[p + 3], xyzuv[p + 4]).setColor(colors[v]);
            }
        }
    }
}

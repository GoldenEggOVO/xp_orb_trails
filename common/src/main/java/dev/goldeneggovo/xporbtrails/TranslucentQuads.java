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
    private long[] scratch = new long[0];
    private int[] offsets = new int[256];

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
        if (quads == 0) return;
        boolean sorted = true;
        for (int i = 0; i < quads; i++) {
            int p = i * 20;
            float x = xyzuv[p] + xyzuv[p + 10], y = xyzuv[p + 1] + xyzuv[p + 11], z = xyzuv[p + 2] + xyzuv[p + 12];
            int depth = Integer.MAX_VALUE - Float.floatToIntBits(x * x + y * y + z * z);
            order[i] = ((long) depth << 32) | i;
            if (i > 0 && order[i] < order[i - 1]) sorted = false;
        }
        if (!sorted) sortDepth(quads);
        if (materialCount == 1) {
            visitor.draw(materialAt(0), 0, quads);
            return;
        }
        int runs = 1;
        for (int i = 1; i < quads; i++) {
            if (materialAt(i) != materialAt(i - 1) && ++runs > MAX_RUNS) {
                groupBands(quads, materialCount);
                break;
            }
        }
        for (int i = 0, end; i < quads; i = end) {
            int id = materialAt(i);
            end = i + 1;
            while (end < quads && materialAt(end) == id) end++;
            visitor.draw(id, i, end);
        }
    }

    // A stable byte pass only needs the depth bits. Ties keep the original vertex order.
    private void sortDepth(int quads) {
        if (quads < 2048) {
            Arrays.sort(order, 0, quads);
            return;
        }
        if (scratch.length < quads) scratch = new long[order.length];
        for (int shift = 32; shift < 64; shift += 8) {
            Arrays.fill(offsets, 0, 256, 0);
            for (int i = 0; i < quads; i++) offsets[(int) (order[i] >>> shift) & 255]++;
            startOffsets(256, 0);
            for (int i = 0; i < quads; i++) {
                long key = order[i];
                scratch[offsets[(int) (key >>> shift) & 255]++] = key;
            }
            long[] swap = order;
            order = scratch;
            scratch = swap;
        }
    }

    // Group only within each original depth band, preserving order within a material.
    private void groupBands(int quads, int materialCount) {
        int bands = Math.max(1, MAX_RUNS / materialCount);
        if (scratch.length < quads) scratch = new long[order.length];
        if (offsets.length < materialCount) offsets = new int[materialCount];
        int start = 0;
        for (int band = 1; band <= bands; band++) {
            int end = (int) Math.ceilDiv((long) band * quads, bands);
            Arrays.fill(offsets, 0, materialCount, 0);
            for (int i = start; i < end; i++) offsets[materialAt(i)]++;
            startOffsets(materialCount, start);
            for (int i = start; i < end; i++) scratch[offsets[materialAt(i)]++] = order[i];
            start = end;
        }
        System.arraycopy(scratch, 0, order, 0, quads);
    }

    private void startOffsets(int buckets, int start) {
        for (int i = 0; i < buckets; i++) {
            int count = offsets[i];
            offsets[i] = start;
            start += count;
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

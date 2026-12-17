package dev.goldeneggovo.xporbtrails;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TranslucentQuadsTest {
    @Test void preservesDepthAndTieOrderInsideUnevenBandsAcrossFrames() {
        var data = new TranslucentQuads();
        var actual = new ArrayList<Integer>();
        var out = (VertexConsumer) Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),
                new Class<?>[]{VertexConsumer.class}, (proxy, method, args) -> {
                    if (method.getName().equals("setColor")) actual.add((int) args[0]);
                    return proxy;
                });
        for (int n : new int[]{257, 8191, 8209, 4096, 31}) {
            data.reset();
            actual.clear();
            int materials = n == 4096 ? 1 : 5;
            var expected = new ArrayList<Integer>();
            for (int i = 0; i < n; i++) {
                expected.add(i);
                data.material(i % materials);
                for (int v = 0; v < 4; v++) data.addVertex(v % 2, v / 2, i * 17 % 319).setColor(i);
            }
            expected.sort(Comparator.comparingInt(i -> -(i * 17 % 319)));
            int runs = 1;
            for (int i = 1; i < n; i++)
                if (expected.get(i) % materials != expected.get(i - 1) % materials) runs++;
            if (runs > 256) {
                int bands = 256 / materials;
                for (int i = 0; i < bands; i++)
                    expected.subList(Math.ceilDiv(n * i, bands), Math.ceilDiv(n * (i + 1), bands))
                            .sort(Comparator.comparingInt(id -> id % materials));
            }
            data.visit(materials, (material, start, end) -> {
                assertEquals(expected.get(start) % materials, material);
                data.emit(out, start, end);
            });
            assertEquals(n * 4, actual.size());
            for (int i = 0; i < n * 4; i++) assertEquals(expected.get(i / 4), actual.get(i));
        }
    }

    private static void add(TranslucentQuads data, int material, int z) {
        data.material(material);
        for (int i = 0; i < 4; i++) data.addVertex(i % 2, i / 2, z).setUv(0, 1).setColor(z);
    }

    @Test void interleavesTexturesAndPlainGeometryInCameraOrder() {
        var data = new TranslucentQuads();
        add(data, 1, 2);
        add(data, 2, 4);
        add(data, 0, 3);
        add(data, 2, 1);
        var materials = new ArrayList<Integer>();
        data.visit(3, (material, start, end) -> materials.add(material));
        assertEquals(List.of(2, 0, 1, 2), materials);
        data.reset();
        data.visit(3, (material, start, end) -> fail("previous frame retained"));
    }

    @Test void adversarialOrderHasBoundedTextureSwitchesAndKeepsEveryQuad() {
        var data = new TranslucentQuads();
        for (int i = 0; i < 4096; i++) add(data, i % 3, i);
        int[] totals = {0, 0};
        data.visit(3, (material, start, end) -> {
            totals[0]++;
            totals[1] += end - start;
        });
        assertTrue(totals[0] <= 256);
        assertEquals(4096, totals[1]);
    }
}

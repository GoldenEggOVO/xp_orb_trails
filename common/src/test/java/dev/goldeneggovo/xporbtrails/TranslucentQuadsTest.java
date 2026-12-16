package dev.goldeneggovo.xporbtrails;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TranslucentQuadsTest {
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

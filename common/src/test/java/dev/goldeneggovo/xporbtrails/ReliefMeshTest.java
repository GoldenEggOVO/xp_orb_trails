package dev.goldeneggovo.xporbtrails;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReliefMeshTest {
    @Test void equalHeightsShareWallsAndStepsKeepOnlyTheTwoExposedLips() {
        var mesh = new ReliefMesh(2, 1);
        mesh.set(0, 1);
        assertEquals(6, mesh.faces());
        mesh.set(1, 1);
        assertEquals(10, mesh.faces());
        mesh.set(1, 2);
        assertEquals(12, mesh.faces());
        mesh.set(0, 0);
        assertEquals(6, mesh.faces());
    }

    @Test void flat64SquareFitsAndHolesExposeNewEdges() {
        var mesh = new ReliefMesh(64, 64);
        for (int i = 0; i < 4096; i++) mesh.set(i, 1);
        assertEquals(2 * 4096 + 4 * 64, mesh.faces());
        mesh.set(127, 0);
        assertEquals(8448, mesh.faces());
        mesh.set(5 * 64 + 6, 0);
        assertEquals(8450, mesh.faces());
        assertTrue(ReliefMesh.nextResolution(64, mesh.faces(), 64) < 8);
    }
}

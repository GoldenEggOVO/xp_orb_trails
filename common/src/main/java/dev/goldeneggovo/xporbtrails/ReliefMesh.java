package dev.goldeneggovo.xporbtrails;

/** Heights are centered on the sprite plane. A step exposes two short strips. */
final class ReliefMesh {
    final int columns;
    private final double[] heights;

    ReliefMesh(int columns, int rows) {
        this.columns = columns;
        heights = new double[columns * rows];
    }

    void set(int i, double height) { heights[i] = height; }
    double height(int i) { return heights[i]; }
    double left(int i) { return i % columns == 0 ? 0 : heights[i - 1]; }
    double right(int i) { return (i + 1) % columns == 0 ? 0 : heights[i + 1]; }
    double above(int i) { return i < columns ? 0 : heights[i - columns]; }
    double below(int i) { return i + columns >= heights.length ? 0 : heights[i + columns]; }

    int faces() {
        int total = 0;
        for (int i = 0; i < heights.length; i++) {
            double h = heights[i];
            if (h > 0) total += 2 + walls(h, left(i)) + walls(h, right(i))
                    + walls(h, above(i)) + walls(h, below(i));
        }
        return total;
    }

    private static int walls(double height, double adjacent) {
        return adjacent >= height ? 0 : adjacent == 0 ? 1 : 2;
    }

    static int nextResolution(int resolution, int faces, int remaining) {
        return Math.min(resolution - 1, (int) (resolution * Math.sqrt((double) remaining / faces)));
    }
}

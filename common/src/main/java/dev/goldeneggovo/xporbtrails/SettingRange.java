package dev.goldeneggovo.xporbtrails;

enum SettingRange {
    POINT_SPACING(0.03, 1.0),
    TRAIL_CAP(8, 256),
    RENDER_RANGE(4.0, 128.0),
    LIFETIME_SECONDS(0.25, 10.0),
    WIDTH(0.02, 1.0),
    CROSS_SECTION_SIDES(2, 32),
    MOTION_SHIFT(0.0, 1.0),
    CAMERA_PUSH(0.0, 1.0),
    SMOOTH_FLOW(0.0, 1.0),
    PICKUP_FADE_SECONDS(0.05, 3.0),
    RAINBOW_SPEED(0.02, 2.0),
    EFFECT_STRENGTH(0.005, 2.0),
    TAIL_WIDTH_SCALE(0.0, 1.5),
    MIDDLE_WIDTH_SCALE(0.0, 2.0),
    HEAD_WIDTH_SCALE(0.05, 2.0),
    PICKUP_FLASH_STRENGTH(0.1, 2.0),
    PICKUP_FLASH_SECONDS(0.08, 1.0),
    PICKUP_FLASH_SIZE(0.02, 8.34),
    RIBBON_REPEAT_LENGTH(0.1, 4.0),
    ORB_SCALE(0.25, 4.0),
    STAMP_SPACING(0.25, 10.0),
    STAMP_SCALE(0.20, 10.0),
    PULSE_SPEED(0.1, 4.0),
    SHARD_COUNT(3, 16),
    SPIRAL_TURNS(0.15, 2.0);

    private final double min;
    private final double max;

    SettingRange(double min, double max) {
        this.min = min;
        this.max = max;
    }

    double min() { return min; }
    double max() { return max; }

    double clamp(double value, double fallback) {
        return Math.clamp(Double.isFinite(value) ? value : fallback, min, max);
    }

    int clamp(int value) {
        return Math.clamp(value, (int) min, (int) max);
    }
}

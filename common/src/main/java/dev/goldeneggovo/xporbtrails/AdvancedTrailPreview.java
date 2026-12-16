package dev.goldeneggovo.xporbtrails;

import com.google.gson.JsonElement;
import net.minecraft.world.phys.Vec3;

import java.util.function.DoubleFunction;

/** Advances the preview in game ticks; the GUI and world use the same path history, expiry and particle code. */
final class AdvancedTrailPreview {
    private TrailRenderer.Trail trail;
    private MenuEffects effects;
    private MotionWorkshopPath motion;
    private long cycle;
    private JsonElement profile;
    private int lastTick;
    private static final long TICK = 50_000_000L;

    void append(EffectFrame out, TrailConfig cfg, DoubleFunction<Vec3> flight, long cycleIndex, double cycleSeconds,
                double collectedAt, double fade) {
        int targetTick = (int) Math.floor(cycleSeconds * 20);
        JsonElement selection = cfg.advanced;
        if (trail == null || cycle != cycleIndex || lastTick > targetTick || profile != selection) {
            trail = new TrailRenderer.Trail();
            effects = new MenuEffects(cfg);
            motion = effects.motion() ? new MotionWorkshopPath() : null;
            trail.advancedState = AdvancedTrails.state(null, cfg);
            lastTick = -1;
            cycle = cycleIndex;
            profile = selection;
        }
        long lifetime = Math.round(cfg.lifetimeSeconds * 1e9);
        long collected = Math.round(collectedAt * 1e9);
        long seed = 31 + cycleIndex;
        while (lastTick < targetTick) {
            int tick = ++lastTick;
            long time = tick * TICK;
            if (tick / 20.0 <= collectedAt) {
                Vec3 center = flight.apply(tick / 20.0);
                if (motion != null) motion.sample(center, tick, effects.brush, OrbEffectOptions.EMPTY, cfg.lifetimeSeconds * 20);
                if (trail.advancedState != null) {
                    Vec3 velocity = center.subtract(flight.apply(Math.max(0, tick - 1) / 20.0)).scale(20);
                    trail.advancedState.move(center, velocity, time, seed);
                }
                if (effects.trail != null) {
                    trail.append(center, time, cfg.pointSpacing);
                    trail.flow(cfg.smoothFlow);
                }
            }
            if (time >= collected) trail.disappear(collected, lifetime);
            trail.expireAdvanced(time, lifetime, seed, cfg);
        }
        long now = Math.round(cycleSeconds * 1e9);
        if (now >= collected) trail.disappear(collected, lifetime);
        trail.expireAdvanced(now, lifetime, seed, cfg);
        Vec3 live = cycleSeconds < collectedAt ? flight.apply(cycleSeconds) : null;
        if (motion != null && fade > 0) {
            double tick = Math.min(cycleSeconds, collectedAt) * 20;
            if (effects.brush != OrbEffectOptions.EMPTY) motion.drawBrush(out, effects.brush, cfg, tick, live, fade);
            if (effects.morph()) motion.drawMorph(out, effects.morph, cfg, tick, live, fade);
        }
        if (fade > 0 && effects.trail != null) {
            long age = AdvancedTrails.crumbles(cfg) ? now : Math.min(now, collected);
            AdvancedTrails.append(out, trail.samples(live), live, age, seed, fade, cfg);
        }
        if (trail.advancedState != null) trail.advancedState.appendParticles(out, now, cfg.effectStrength);
    }
}

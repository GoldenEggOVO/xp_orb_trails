package dev.goldeneggovo.xporbtrails;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads the selected modules without touching the world's workshop state. */
final class MenuEffects {
    private static final List<String> PICKUP = List.of("ink", "events", "assemble", "fracture", "hand");
    private static final List<String> BODY = List.of("directional", "relief", "rig");
    private final Map<String, JsonObject> workshop = new LinkedHashMap<>();
    private final JsonObject advanced;
    final AdvancedTrailStyle trail;
    final OrbEffectOptions brush, morph;

    MenuEffects(TrailConfig c) {
        advanced = c.advanced;
        if (advanced.has("workshop")) {
            for (var item : advanced.getAsJsonArray("workshop")) {
                var effect = item.getAsJsonObject();
                workshop.put(effect.get("type").getAsString(), effect);
            }
        }
        trail = AdvancedTrails.style(c);
        brush = options("brush");
        morph = options("morph");
    }

    private OrbEffectOptions options(String name) {
        var item = workshop.get(name);
        return item == null ? OrbEffectOptions.EMPTY : new OrbEffectOptions(item);
    }

    List<String> pickup() {
        var modules = modules("pickup", PICKUP);
        modules.removeIf(type -> (type.equals("events") || type.equals("ink"))
                && "flight".equals(options(type).text("trigger", "pickup")));
        return modules;
    }
    List<String> body() { return modules("body", BODY); }

    private List<String> modules(String section, List<String> types) {
        var result = new ArrayList<String>();
        if (advanced.has(section)) result.add(advanced.getAsJsonObject(section).get("type").getAsString());
        for (String type : types) if (workshop.containsKey(type)) result.add(type);
        return result;
    }

    boolean extraFlash(TrailConfig c) { return c.pickupFlash && !"none".equals(c.pickupFlashStyle); }
    boolean rig() { return workshop.containsKey("rig"); }
    boolean morph() { return morph != OrbEffectOptions.EMPTY; }
    boolean motion() { return brush != OrbEffectOptions.EMPTY || morph(); }
    boolean replacesTrail() { return trail != null || motion(); }
    boolean geometry() { return trail != null && trail.geometry != AdvancedTrailStyle.Geometry.PARTICLES; }
    boolean followsPath() {
        return geometry() || trail != null && trail.particles != null && trail.particles.birth() == AdvancedTrailStyle.Birth.EXPIRY;
    }
    boolean widthShape() { return geometry() && trail.width == null; }

    boolean width() {
        return geometry() || brush != OrbEffectOptions.EMPTY && Double.isNaN(brush.number("width", Double.NaN, .005, 1))
                || morph() && Double.isNaN(morph.number("radius", Double.NaN, .005, 1));
    }

    boolean sharedColors() {
        if (morph() && morph.color("color", 0) == 0 || brush != OrbEffectOptions.EMPTY && brush.color("color", 0) == 0) return true;
        if (trail == null || trail.color != null) return false;
        if (trail.particles != null && trail.particles.birth() == AdvancedTrailStyle.Birth.EXPIRY) return true;
        return geometry() && (trail.geometry != AdvancedTrailStyle.Geometry.RIBBON
                || trail.strands.stream().anyMatch(s -> s.color() < 0));
    }

    List<String> trails() {
        var types = new ArrayList<String>();
        if (trail != null) types.add(advanced.getAsJsonObject("trail").get("geometry").getAsString());
        if (brush != OrbEffectOptions.EMPTY) types.add("brush");
        if (morph()) types.add("morph");
        return types;
    }

    List<String> worldOnly() {
        var types = new ArrayList<String>();
        for (String type : workshop.keySet()) {
            if (!type.equals("brush") && !type.equals("morph")) types.add(type);
        }
        if (advanced.has("scene") && !advanced.getAsJsonArray("scene").isEmpty()) types.add("scene");
        if (advanced.has("optics")) types.add("optics");
        return types;
    }

    static void ordinary(TrailConfig c) {
        var next = c.advanced.deepCopy();
        next.remove("trail");
        if (next.has("workshop")) {
            var effects = next.getAsJsonArray("workshop");
            effects.asList().removeIf(item -> switch (item.getAsJsonObject().get("type").getAsString()) {
                case "brush", "morph" -> true;
                default -> false;
            });
            if (effects.isEmpty()) next.remove("workshop");
        }
        c.advanced = next;
    }
}

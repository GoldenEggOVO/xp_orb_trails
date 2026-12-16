package dev.goldeneggovo.xporbtrails;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

final class AdvancedSettings {
    private static final Set<String> BODY =
            Set.of("planet", "firefly", "magnet", "tentacles", "droplet", "bird");
    private static final Set<String> PICKUP =
            Set.of("petals", "fireworks", "ripple", "rebound", "vortex");

    static void validate(JsonObject settings) {
        for (var e : settings.entrySet()) {
            String key = e.getKey();
            JsonElement value = e.getValue();
            if (key.equals("workshop")) {
                Workshop.validate(value);
                continue;
            }
            if (key.equals("scene")) {
                SceneRule.parse(value);
                continue;
            }
            if (!value.isJsonObject())
                throw new IllegalArgumentException("advanced." + key + " must be an object");
            var obj = value.getAsJsonObject();
            switch (key) {
                case "body" -> requireType(obj, BODY, key);
                case "pickup" -> requireType(obj, PICKUP, key);
                case "trail" -> AdvancedTrails.validate(obj);
                case "optics" -> requireType(obj, Set.of("heat", "light"), key);
                default -> throw new IllegalArgumentException("Unknown advanced field " + key);
            }
        }
    }

    // Personal settings can be repaired independently. Imported profiles still use strict validation.
    static void recover(JsonObject settings, Consumer<String> diagnostic) {
        for (var key : List.copyOf(settings.keySet())) {
            JsonElement value = settings.get(key);
            JsonObject section = new JsonObject();
            section.add(key, value);
            try {
                validate(section);
            } catch (IllegalArgumentException invalid) {
                settings.remove(key);
                if (("workshop".equals(key) || "scene".equals(key)) && value.isJsonArray()) {
                    var valid = new com.google.gson.JsonArray();
                    section.add(key, valid);
                    int index = 0;
                    for (var item : value.getAsJsonArray()) {
                        valid.add(item);
                        try {
                            validate(section);
                        } catch (IllegalArgumentException badItem) {
                            valid.remove(valid.size() - 1);
                            diagnostic.accept("advanced." + key + "[" + index + "]: " + badItem.getMessage());
                        }
                        index++;
                    }
                    if (!valid.isEmpty()) settings.add(key, valid);
                } else {
                    diagnostic.accept("advanced." + key + ": " + invalid.getMessage());
                }
            }
        }
        warnings(settings).forEach(diagnostic);
    }

    private static final Set<String> BODY_FIELDS = Set.of("type", "lifetimeTicks", "radius", "size", "color",
            "nodes", "count", "launchSpeed", "attraction", "fieldSpeed", "glideSpeed", "hoverSpeed", "stretchGain",
            "spring", "damping", "spacing", "glideSprite", "hoverSprite", "sprite", "tiltDegrees", "yawDegrees",
            "precessionDegrees", "ringWidth", "segments", "coreColor");
    private static final Set<String> PICKUP_FIELDS = Set.of("type", "gravity", "speed", "size", "color",
            "lifetimeTicks", "probeDepth", "count", "radius", "perTick", "accent", "restitution", "contacts",
            "attraction", "tangent", "flutter", "children", "childSpeed", "childLifetimeTicks", "fallTicks",
            "rings", "segments", "delayTicks", "sprite", "spinScale");
    private static final Set<String> OPTICS_FIELDS = Set.of("type", "radius", "strength", "speed", "color", "maxOrbs");
    private static final Set<String> SCENE_FIELDS = Set.of("type", "radius", "width", "range", "threshold",
            "count", "duration", "color", "secondary", "sound", "sprite", "biomes");

    static List<String> warnings(JsonObject settings) {
        var messages = new ArrayList<String>();
        if (settings == null) return messages;
        inspect(settings.get("body"), "body", BODY_FIELDS, messages);
        inspect(settings.get("pickup"), "pickup", PICKUP_FIELDS, messages);
        inspect(settings.get("optics"), "optics", OPTICS_FIELDS, messages);
        if (settings.has("scene") && settings.get("scene").isJsonArray()) {
            int i = 0;
            for (var rule : settings.getAsJsonArray("scene"))
                inspect(rule, "scene[" + i++ + "]", SCENE_FIELDS, messages);
        }
        return messages;
    }

    private static void inspect(JsonElement element, String path, Set<String> allowed, List<String> messages) {
        if (element == null || !element.isJsonObject()) return;
        for (var entry : element.getAsJsonObject().entrySet()) {
            String key = entry.getKey();
            String field = "advanced." + path + "." + key;
            if (!allowed.contains(key)) {
                messages.add(field + ": unknown field, ignored");
                continue;
            }
            if ("biomes".equals(key)) continue;
            var primitive = entry.getValue().isJsonPrimitive() ? entry.getValue().getAsJsonPrimitive() : null;
            String expected = switch (key) {
                case "sprite", "hoverSprite", "glideSprite", "type", "sound" ->
                        primitive != null && primitive.isString() ? null : "string";
                case "accent", "color", "secondary", "coreColor" -> primitive != null && primitive.isString()
                        && primitive.getAsString().matches("#[0-9a-fA-F]{6}") ? null : "#RRGGBB";
                default -> primitive != null && primitive.isNumber() && Double.isFinite(primitive.getAsDouble())
                        ? null : "finite number";
            };
            if (expected != null) messages.add(field + ": expected " + expected + ", using default");
        }
    }

    static String requireType(JsonObject obj, Set<String> types, String section) {
        var v = obj.get("type");
        if (v == null
                || !v.isJsonPrimitive()
                || !v.getAsJsonPrimitive().isString()
                || !types.contains(v.getAsString()))
            throw new IllegalArgumentException("Unknown or missing advanced." + section + ".type");
        return v.getAsString();
    }

    private AdvancedSettings() {}
}

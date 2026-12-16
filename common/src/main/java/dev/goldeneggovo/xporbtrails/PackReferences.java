package dev.goldeneggovo.xporbtrails;

import com.google.common.hash.Hashing;
import com.google.gson.JsonElement;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** One catalog for the client. A missing namespace is changed only by an explicit choice. */
final class PackReferences {
    private static Map<String, Path> archives = Map.of();
    private static Set<Path> damaged = Set.of();
    private static final Map<String, String> fingerprints = new HashMap<>();
    private static final Set<String> SPRITE_FIELDS = Set.of("sprite", "hoverSprite", "glideSprite", "heightMap", "fractureMap");

    static void catalog(Map<String, Path> sources, Set<Path> unreadable) {
        archives.forEach((suffix, path) -> {
            if (unreadable.contains(path)) sources.putIfAbsent(suffix, path);
        });
        damaged = Set.copyOf(unreadable);
        archives = Map.copyOf(sources);
        fingerprints.clear();
    }

    static void unreadableDirectory(Path directory) {
        var paths = new HashSet<Path>();
        for (var path : archives.values()) if (directory.equals(path.getParent())) paths.add(path);
        catalog(new HashMap<>(), paths);
    }

    static String digest(byte[]... parts) {
        var hash = Hashing.sha256().newHasher();
        for (var part : parts) hash.putInt(part.length).putBytes(part);
        return hash.hash().toString();
    }

    static void track(String id, String fingerprint) {
        fingerprints.put(id, fingerprint);
    }

    static boolean unchanged(String id, String digest) {
        return digest.equals(fingerprints.get(id));
    }

    static String base(String id) {
        int suffix = id.lastIndexOf(':');
        return suffix > id.indexOf(':') ? id.substring(0, suffix) : id;
    }

    static Path archive(String id) {
        return archives.get(id.substring(base(id).length()));
    }

    static String source(String id) {
        Path path = archive(id);
        return path == null ? null : path.getFileName().toString();
    }

    static boolean unreadable(String id) {
        var path = archive(id);
        return path != null && damaged.contains(path);
    }

    static boolean unreadablePack(String name) {
        return damaged.stream().anyMatch(p -> p.getFileName().toString().equals(name));
    }

    private record Reference(String field, String id, AssetRole role, boolean directional) {
        String problem() {
            boolean sprite = SpriteLibrary.isSpriteId(id);
            boolean effect = field.equals("flightEffect") || field.equals("pickupFlashStyle");
            if ((!sprite && !(effect && EffectLibrary.isFileId(id))) || role != null && !role.accepts(id)) {
                return "expected " + (effect ? "effect or " : "") + "sprite" + (role == null ? "" : " for " + role.folder);
            }
            if (sprite) {
                var sheet = XpOrbTrailsClient.sprites().get(id);
                if (sheet == null) return "missing sprite";
                if (directional && sheet.frameCount() % 8 != 0) return "expected a multiple of 8 frames, got " + sheet.frameCount();
            } else if (!XpOrbTrailsClient.effects().containsKey(id)) return "missing effect";
            return null;
        }
    }

    private static List<Reference> references(ProfileSettings settings) {
        var refs = new ArrayList<Reference>();
        if (!"none".equals(settings.flightEffect)) refs.add(new Reference("flightEffect", settings.flightEffect, AssetRole.ORB, false));
        if (!"none".equals(settings.pickupFlashStyle)) refs.add(new Reference("pickupFlashStyle", settings.pickupFlashStyle, AssetRole.PICKUP, false));
        if (!"none".equals(settings.trailSprite) && !"body".equals(settings.trailSprite))
            refs.add(new Reference("trailSprite", settings.trailSprite, AssetRole.TRAIL, false));
        collect(settings.advanced, "advanced", AssetRole.ORB, refs);
        return refs;
    }

    private static void collect(JsonElement value, String path, AssetRole role, List<Reference> refs) {
        if (value.isJsonArray()) {
            int i = 0;
            for (var entry : value.getAsJsonArray()) collect(entry, path + "[" + i++ + "]", role, refs);
        } else if (value.isJsonObject()) {
            var node = value.getAsJsonObject();
            var options = new OrbEffectOptions(node);
            if (path.equals("advanced.pickup")) role = AssetRole.PICKUP;
            else if ("hoops".equals(options.type)) role = AssetRole.TRAIL;
            else if ("events".equals(options.type) || "ink".equals(options.type)) role = null;
            for (String key : SPRITE_FIELDS) {
                String id = options.text(key, options.defaultSprites().getOrDefault(key, ""));
                if (!id.isEmpty() && !id.equals("none")) refs.add(new Reference(path + "." + key, id, role, "directional".equals(options.type)));
            }
            for (var entry : node.entrySet()) {
                if (entry.getValue().isJsonArray() || entry.getValue().isJsonObject())
                    collect(entry.getValue(), path + "." + entry.getKey(), role, refs);
            }
        }
    }

    static Set<String> dependencies(ProfileSettings settings) {
        var ids = new TreeSet<String>();
        for (var ref : references(settings)) ids.add(ref.id);
        return ids;
    }

    static boolean missing(ProfileSettings settings) {
        return references(settings).stream().anyMatch(r -> r.problem() != null);
    }

    static void checkCurrent(TrailConfig config, java.util.function.Consumer<String> warning) {
        check("xp_orb_trails.json", config, warning);
        for (int i = 0; i < config.savedProfiles.size(); i++)
            check("xp_orb_trails.json savedProfiles[" + i + "]", config.savedProfiles.get(i), warning);
    }

    static void check(TrailConfig config, List<FileTrailStyles.Style> styles) {
        checkCurrent(config, message -> org.slf4j.LoggerFactory.getLogger("XP Orb Trails").warn("{}", message));
        for (var style : styles) {
            String path = style.source();
            if (style.pack() != null) path = style.pack() + "!" + path.substring(path.indexOf('/'));
            check(path, style.settings(), PackDiagnostics::warn);
        }
    }

    private static void check(String source, ProfileSettings settings, java.util.function.Consumer<String> warning) {
        for (var ref : references(settings)) {
            String problem = ref.problem();
            if (problem != null)
                warning.accept(source + ": " + ref.field + " = " + ref.id + " (" + problem + ", artwork skipped)");
        }
    }

    record Choice(String label, Map<String, String> replacements) {
        void apply(TrailConfig config) {
            if (!fingerprints.keySet().containsAll(replacements.values())) return;
            replace(config, replacements);
            for (var saved : config.savedProfiles) replace(saved, replacements);
        }
    }

    static List<Choice> choices(TrailConfig config) {
        var groups = new TreeMap<String, Set<String>>();
        var ids = dependencies(config);
        for (var saved : config.savedProfiles) ids.addAll(dependencies(saved));
        for (var id : ids) {
            if (XpOrbTrailsClient.sprites().containsKey(id) || XpOrbTrailsClient.effects().containsKey(id)) continue;
            String group = id.equals(base(id)) ? id : id.substring(base(id).length());
            groups.computeIfAbsent(group, k -> new LinkedHashSet<>()).add(id);
        }
        var result = new ArrayList<Choice>();
        for (var group : groups.values()) {
            for (String suffix : new TreeSet<>(archives.keySet())) {
                var replacements = new TreeMap<String, String>();
                for (String id : group) replacements.put(id, base(id) + suffix);
                if (!fingerprints.keySet().containsAll(replacements.values())) continue;
                String label = archives.get(suffix).getFileName() + " ← " + group.iterator().next();
                result.add(new Choice(label, Map.copyOf(replacements)));
            }
        }
        return List.copyOf(result);
    }

    static void replace(ProfileSettings settings, Map<String, String> ids) {
        settings.flightEffect = ids.getOrDefault(settings.flightEffect, settings.flightEffect);
        settings.trailSprite = ids.getOrDefault(settings.trailSprite, settings.trailSprite);
        settings.pickupFlashStyle = ids.getOrDefault(settings.pickupFlashStyle, settings.pickupFlashStyle);
        var updated = settings.advanced.deepCopy();
        PresetPacks.bindArtwork(updated, ids);
        if (!updated.equals(settings.advanced)) settings.advanced = updated;
    }

    private PackReferences() {}
}

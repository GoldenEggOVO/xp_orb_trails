package dev.goldeneggovo.xporbtrails;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.zip.ZipFile;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Index ZIP entries first. Only one archive remains open while each library reads its files. */
final class PresetPacks implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger("XP Orb Trails");
    static final String ID_SUFFIX = "(?::[0-9a-f]{32})?";
    private FileSystem mounted;
    private Path active;
    final List<Profile> profiles = new ArrayList<>();
    final Map<String, Source> sprites = new TreeMap<>();
    final Map<String, Source> effects = new TreeMap<>();

    record Source(Path path, String entry, PresetPacks owner) {
        static final Comparator<Map.Entry<String, Source>> ORDER = Comparator
                .<Map.Entry<String, Source>, Boolean>comparing(e -> e.getValue().owner != null)
                .thenComparing(e -> e.getValue().path);

        Source(Path file) { this(file, null, null); }
        Path open() throws IOException {
            return owner == null ? path : owner.open(path).getPath(entry);
        }
        String label() {
            return owner == null ? path.toString() : path.getFileName() + "!" + entry;
        }
    }

    record Profile(Source file, String pack, Map<String, String> references, String source) {}
    private record Pack(Path archive, String id, List<Source> files, Map<String, Source> artwork) {}

    private FileSystem open(Path archive) throws IOException {
        if (!archive.equals(active)) {
            close();
            mounted = FileSystems.newFileSystem(archive, Map.of());
            active = archive;
        }
        return mounted;
    }

    int scan(Path directory) {
        long started = System.nanoTime();
        List<Path> archives;
        try {
            Files.createDirectories(directory);
            try (var files = Files.list(directory)) {
                archives = files.filter(p -> Files.isRegularFile(p, NOFOLLOW_LINKS))
                        .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip"))
                        .sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
            }
        } catch (IOException | UncheckedIOException e) {
            PackDiagnostics.warn("Could not list XP Orb Trails packs in " + directory + ": " + e.getMessage());
            PackReferences.unreadableDirectory(directory);
            return 1;
        }
        int errors = 0;
        int entries = 0;
        var packs = new ArrayList<Pack>();
        var counts = new HashMap<String, Integer>();
        var unreadable = new HashSet<Path>();
        for (var archive : archives) {
            try {
                if (packs.size() >= 128) throw new IOException("Combined limit of 128 packs reached");
                if (Files.size(archive) > 64L * 1024 * 1024) throw new IOException("ZIP exceeds 64 MiB");
                try (var zip = new ZipFile(archive.toFile())) {
                    if (zip.size() > 4096) throw new IOException("ZIP exceeds 4096 entries");
                    if (entries + zip.size() > 16384) throw new IOException("Combined limit of 16384 ZIP entries reached");
                    entries += zip.size();
                }
                Pack pack = load(archive);
                packs.add(pack);
                if (pack.id != null) counts.merge(pack.id, 1, Integer::sum);
            } catch (IOException | IllegalArgumentException | UncheckedIOException | JsonParseException e) {
                PackDiagnostics.warn(archive.getFileName() + ": " + e.getMessage());
                unreadable.add(archive);
                errors++;
            }
        }
        var sources = new TreeMap<String, Path>();
        for (var pack : packs) {
            String filename = pack.archive.getFileName().toString();
            String key = filename;
            if (pack.id != null) {
                key = "\0pack:" + pack.id;
                if (counts.get(pack.id) > 1) {
                    PackDiagnostics.warn(filename + ": duplicate pack ID " + pack.id + ", select a source to relink");
                    key += ":" + filename;
                    errors++;
                }
            }
            String suffix = ":" + UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
            sources.put(suffix, pack.archive);
            var references = new TreeMap<String, String>();
            pack.artwork.forEach((id, source) -> {
                references.put(id, id + suffix);
                (id.startsWith("sprite:") ? sprites : effects).put(id + suffix, source);
            });
            var ids = Map.copyOf(references);
            for (var file : pack.files) {
                String source = suffix.substring(1) + file.entry.substring(file.entry.lastIndexOf("/profiles/"));
                profiles.add(new Profile(file, filename, ids, source));
            }
        }
        PackReferences.catalog(sources, unreadable);
        LOGGER.debug("Scanned {} packs / {} entries in {} ms", packs.size(), entries, (System.nanoTime() - started) / 1e6);
        return errors;
    }

    void checkReferences(TrailConfig config, List<FileTrailStyles.Style> styles) {
        close();
        PackReferences.check(config, styles);
    }

    private Pack load(Path archive) throws IOException {
        try (var fs = FileSystems.newFileSystem(archive, Map.of())) {
            Path root = contentRoot(fs.getPath("/"));
            String id = null;
            Path manifest = root.resolve("pack.json");
            if (Files.exists(manifest)) {
                var json = JsonParser.parseString(new String(AssetFiles.read(manifest, 16384), StandardCharsets.UTF_8));
                var value = json.isJsonObject() ? json.getAsJsonObject().get("id") : null;
                if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                        || !value.getAsString().matches("[a-z0-9][a-z0-9._-]{0,63}"))
                    throw new IOException("pack.json: expected id matching [a-z0-9][a-z0-9._-]{0,63}");
                id = value.getAsString();
            }
            var artwork = new TreeMap<String, Path>();
            for (var role : AssetRole.values()) {
                collect(root, role, "sprites", artwork);
                if (role != AssetRole.TRAIL) collect(root, role, "effects", artwork);
            }
            var files = Files.isDirectory(root.resolve("profiles")) ? FileTrailStyles.jsonFiles(root.resolve("profiles")) : List.<Path>of();
            if (files.isEmpty() && artwork.isEmpty()) throw new IOException("No profiles or artwork found");
            var sources = new TreeMap<String, Source>();
            artwork.forEach((name, path) -> sources.put(name, new Source(archive, path.toString(), this)));
            return new Pack(archive, id, files.stream().map(p -> new Source(archive, p.toString(), this)).toList(), sources);
        }
    }

    private static void collect(Path root, AssetRole role, String kind, Map<String, Path> dest) throws IOException {
        Path directory = root.resolve(role.folder).resolve(kind);
        if (!Files.isDirectory(directory)) return;
        boolean sprite = kind.equals("sprites");
        AssetFiles.collect(directory, (sprite ? "sprite:" : "file:") + role.folder + "/", sprite, dest);
    }

    private static boolean hasContent(Path root) {
        if (Files.isDirectory(root.resolve("profiles"))) return true;
        for (var role : AssetRole.values()) {
            if (Files.isDirectory(root.resolve(role.folder).resolve("sprites"))
                    || role != AssetRole.TRAIL && Files.isDirectory(root.resolve(role.folder).resolve("effects"))) return true;
        }
        return false;
    }

    private static Path atRoot(Path dir) {
        for (var candidate : List.of(dir, dir.resolve("xp_orb_trails"), dir.resolve("config/xp_orb_trails")))
            if (hasContent(candidate)) return candidate;
        return null;
    }

    static Path contentRoot(Path root) throws IOException {
        var direct = atRoot(root);
        if (direct != null) return direct;
        try (var entries = Files.list(root)) {
            var matches = entries.filter(Files::isDirectory)
                    .filter(p -> !p.getFileName().toString().startsWith(".") && !p.getFileName().toString().equals("__MACOSX"))
                    .map(PresetPacks::atRoot).filter(java.util.Objects::nonNull).limit(2).toList();
            if (matches.size() == 1) return matches.getFirst();
        }
        throw new IOException("Expected one pack root containing profiles or role artwork folders");
    }

    static void bindArtwork(JsonObject settings, Map<String, String> ids) {
        bind(settings, ids);
        for (String section : List.of("body", "pickup")) {
            if (settings.has(section)) bindDefaultSprites(settings.getAsJsonObject(section), ids);
        }
        if (settings.has("workshop")) {
            for (var node : settings.getAsJsonArray("workshop")) bindDefaultSprites(node.getAsJsonObject(), ids);
        }
    }

    private static void bindDefaultSprites(JsonObject node, Map<String, String> ids) {
        new OrbEffectOptions(node).defaultSprites().forEach((field, sprite) -> {
            if (!node.has(field) && ids.containsKey(sprite)) node.addProperty(field, ids.get(sprite));
        });
    }

    private static JsonElement bind(JsonElement value, Map<String, String> ids) {
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            String replacement = ids.get(value.getAsString());
            if (replacement != null) return new JsonPrimitive(replacement);
        } else if (value.isJsonObject()) {
            for (var entry : value.getAsJsonObject().entrySet()) entry.setValue(bind(entry.getValue(), ids));
        } else if (value.isJsonArray()) {
            var array = value.getAsJsonArray();
            for (int i = 0; i < array.size(); i++) array.set(i, bind(array.get(i), ids));
        }
        return value;
    }

    @Override public void close() {
        if (mounted == null) return;
        try {
            mounted.close();
        } catch (IOException e) {
            LOGGER.warn("Could not close XP Orb Trails pack: {}", e.getMessage());
        }
        mounted = null;
        active = null;
    }
}

package dev.goldeneggovo.xporbtrails;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

final class SpriteLibrary {
    private static final Logger LOGGER = LoggerFactory.getLogger("XP Orb Trails");
    private static final Pattern ID = Pattern.compile("sprite:(orb|pickup|trail)/[a-z0-9_-]{1,64}" + PresetPacks.ID_SUFFIX);
    private static final String EXAMPLE = "comet-strip/comet.png";
    private static final int MAX_SHEETS = 64;
    private static final int MAX_TOTAL_PIXELS = 16 * 1024 * 1024;
    private static final int MAX_JSON_BYTES = 1024 * 1024;
    private final Path directory;
    private final Map<String, String> fingerprints = new TreeMap<>();
    private volatile RoleAssets<SpriteSheet> assets = new RoleAssets<>(Map.of());

    SpriteLibrary(Path directory) {
        this.directory = directory;
    }

    static boolean isSpriteId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    Map<String, SpriteSheet> sheets() {
        return assets.all;
    }

    Map<String, SpriteSheet> sheets(AssetRole role) {
        return assets.forRole(role);
    }

    synchronized int reload() {
        return reload(Map.of());
    }

    synchronized int reload(Map<String, PresetPacks.Source> packed) {
        List<Map.Entry<String, PresetPacks.Source>> folders;
        Map<String, SpriteSheet> sheets = assets.all;
        int errors = 0;
        try {
            // Reserve capacity across all roles for previously loaded sheets first.
            var sources = AssetFiles.find(directory, "sprites", EXAMPLE);
            sources.putAll(packed);
            folders = sources.entrySet().stream()
                    .sorted(Comparator.<Map.Entry<String, PresetPacks.Source>, Boolean>comparing(entry -> !sheets.containsKey(entry.getKey()))
                            .thenComparing(PresetPacks.Source.ORDER)).toList();
        } catch (IOException | UncheckedIOException exception) {
            PackDiagnostics.warn("Could not read sprite directory " + directory + ": " + exception.getMessage());
            return errors + 1;
        }
        Map<String, SpriteSheet> loaded = new TreeMap<>();
        int availablePixels = MAX_TOTAL_PIXELS;
        long decodeTime = 0;
        int decodedPixels = 0, reused = 0;
        var budget = new AssetFiles.Budget(512, 128);
        for (var entry : sheets.entrySet()) {
            if (!PackReferences.unreadable(entry.getKey())) continue;
            loaded.put(entry.getKey(), entry.getValue());
            availablePixels -= entry.getValue().width() * entry.getValue().height();
        }
        for (var entry : folders) {
            SpriteSheet previous = sheets.get(entry.getKey());
            if (previous != null) availablePixels -= previous.width() * previous.height();
        }
        for (var entry : folders) {
            String id = entry.getKey();
            SpriteSheet previous = sheets.get(id);
            if (previous != null) availablePixels += previous.width() * previous.height();
            SpriteSheet sheet;
            try {
                Path folder = entry.getValue().open();
                String stem = folder.getFileName().toString();
                if (stem.contains(":") || !isSpriteId(id)) throw new IOException("Expected a folder name matching [a-z0-9_-]{1,64}");
                var files = files(folder, budget, loaded.size());
                if (files == null) continue;
                String fingerprint = files.fingerprint();
                if (previous != null && fingerprint.equals(fingerprints.get(id))) {
                    sheet = previous;
                    reused++;
                } else {
                    long started = System.nanoTime();
                    sheet = files.decode(stem, availablePixels);
                    decodeTime += System.nanoTime() - started;
                    decodedPixels += sheet.width() * sheet.height();
                    fingerprints.put(id, fingerprint);
                }
                PackReferences.track(id, fingerprint);
            } catch (IOException | UncheckedIOException | InvalidPathException exception) {
                PackDiagnostics.warn(entry.getValue().label() + ": " + exception.getMessage()
                        + (previous == null ? " (skipped)" : " (using previous sprite)"));
                sheet = previous;
                errors++;
            }
            if (sheet != null) {
                loaded.put(id, sheet);
                availablePixels -= sheet.width() * sheet.height();
            }
        }
        fingerprints.keySet().retainAll(loaded.keySet());
        assets = new RoleAssets<>(loaded);
        LOGGER.debug("Reused {} atlases, decoded {} pixels in {} ms", reused, decodedPixels, decodeTime / 1e6);
        return errors;
    }

    record SheetFiles(String image, byte[] png, String descriptor, byte[] json, JsonObject settings) {
        String fingerprint() {
            return PackReferences.digest(json, png);
        }

        SpriteSheet decode(String stem, int availablePixels) throws IOException {
            ImageReader reader = ImageIO.getImageReadersByFormatName("PNG").next();
            try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(png))) {
                reader.setInput(stream, true, true);
                return SpriteSheet.read(reader, settings, stem, availablePixels);
            } finally {
                reader.dispose();
            }
        }
    }

    static SheetFiles files(Path folder, AssetFiles.Budget budget, int loadedCount) throws IOException {
        Path json = null, singlePng = null;
        int pngCount = 0;
        try (var paths = Files.list(folder)) {
            var entries = paths.iterator();
            while (entries.hasNext()) {
                Path file = entries.next();
                String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) continue;
                if (name.endsWith(".json")) {
                    if (json != null) throw new IOException("Expected at most one JSON descriptor per sprite folder");
                    json = file;
                } else if (name.endsWith(".png")) {
                    pngCount++;
                    singlePng = file;
                }
            }
        }
        if (json == null && pngCount == 0) return null;
        if (loadedCount >= MAX_SHEETS) throw new IOException("At most " + MAX_SHEETS + " sprite atlases can be loaded");
        byte[] descriptorBytes = json == null ? new byte[0] : budget.read(json, MAX_JSON_BYTES);
        JsonObject descriptor = json == null ? new JsonObject() : readJson(descriptorBytes);
        JsonObject imageFields = descriptor.has("meta") ? SpriteSheet.object(descriptor.get("meta"), "meta") : descriptor;
        Path png = null;
        if (imageFields.has("image")) {
            String filename = SpriteSheet.string(imageFields, "image");
            if (!filename.toLowerCase(Locale.ROOT).endsWith(".png") || filename.contains("/") || filename.contains("\\")
                    || filename.contains(":") || filename.indexOf(0) >= 0) {
                throw new IOException("image must be a PNG filename in this sprite folder");
            }
            Path requested = folder.resolve(filename);
            if (Files.exists(requested, NOFOLLOW_LINKS)) {
                if (!Files.isRegularFile(requested, NOFOLLOW_LINKS)) throw new IOException("Expected a local PNG: " + filename);
                png = requested;
            }
        }
        if (png == null) {
            if (pngCount != 1) throw new IOException("Expected one PNG, or a descriptor naming an existing PNG");
            png = singlePng;
        }
        return new SheetFiles(png.getFileName().toString(), budget.read(png, 32 * 1024 * 1024),
                json == null ? null : json.getFileName().toString(), descriptorBytes, descriptor);
    }

    private static JsonObject readJson(byte[] bytes) throws IOException {
        try (var json = new JsonReader(new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8.newDecoder()))) {
            json.setStrictness(Strictness.STRICT);
            JsonObject result = SpriteSheet.object(JsonParser.parseReader(json), "sprite descriptor");
            if (json.peek() != JsonToken.END_DOCUMENT) throw new IOException("Unexpected data after JSON descriptor");
            return result;
        } catch (JsonParseException exception) {
            throw new IOException("Invalid sprite descriptor: " + exception.getMessage(), exception);
        }
    }
}

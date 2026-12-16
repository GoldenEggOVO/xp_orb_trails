package dev.goldeneggovo.xporbtrails;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Exports only the current appearance. Copying artwork requires explicit redistribution permission. */
final class PackExporter {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Pattern CREDIT = Pattern.compile("(?i)(licen[cs]e|copying|notice|credits?|authors?|source|attribution)(\\.(txt|md))?");

    static Path export(Path assetDirectory, TrailConfig config) throws IOException {
        return export(assetDirectory, config, false);
    }

    static Path export(Path assetDirectory, TrailConfig config, boolean includeArtwork) throws IOException {
        Path folder = Files.createDirectories(assetDirectory.resolve("exports"));
        if (!Files.isDirectory(folder, NOFOLLOW_LINKS)) throw new IOException("Expected local exports directory");
        Path output = Files.createTempFile(folder, "xp_orb_trails-", ".zip");
        boolean complete = false;
        try {
            var settings = new TrailConfig.SavedProfile("Current", config);
            var dependencies = new JsonObject();
            var ids = new HashMap<String, String>();
            var budget = new AssetFiles.Budget(4093, 128);
            try (var zip = new ZipOutputStream(Files.newOutputStream(output))) {
                for (String id : PackReferences.dependencies(settings)) {
                    var info = new JsonObject();
                    dependencies.add(id, info);
                    String source = PackReferences.source(id);
                    if (source != null) info.addProperty("pack", source);
                    if (!includeArtwork) continue;
                    String base = PackReferences.base(id);
                    String local = base;
                    for (int n = 2; ids.containsValue(local); n++) {
                        String suffix = "-" + n;
                        int limit = base.indexOf('/') + 1 + 64 - suffix.length();
                        local = base.substring(0, Math.min(limit, base.length())) + suffix;
                    }
                    ids.put(id, local);
                    info.addProperty("includedAs", local);
                    var credits = new JsonArray();
                    info.add("credits", credits);
                    Path archive = PackReferences.archive(id);
                    if (archive == null) {
                        copy(zip, assetDirectory, id, local, credits, budget);
                    } else {
                        if (!Files.isRegularFile(archive, NOFOLLOW_LINKS) || !assetDirectory.resolve("packs").equals(archive.getParent()))
                            throw new IOException("Pack not found: " + source);
                        try (var fs = FileSystems.newFileSystem(archive, Map.of())) {
                            copy(zip, PresetPacks.contentRoot(fs.getPath("/")), id, local, credits, budget);
                        }
                    }
                }
                if (!ids.isEmpty()) PackReferences.replace(settings, ids);
                var profile = GSON.toJsonTree(settings, ProfileSettings.class).getAsJsonObject();
                profile.remove("enabled");
                profile.remove("trailCap");
                profile.remove("renderRange");
                profile.addProperty("version", 1);
                profile.addProperty("startColor", color(settings.startColor));
                profile.addProperty("endColor", color(settings.endColor));
                var stops = new JsonArray();
                for (int color : settings.gradientStops) stops.add(color(color));
                profile.add("gradientStops", stops);
                byte[] data = json(profile);
                if (data.length > 1024 * 1024) throw new IOException("Profile exceeds 1 MiB");
                add(zip, "profiles/current.json", data);
                add(zip, "dependencies.json", json(dependencies));
                add(zip, "pack.json", json(Map.of("id", "xot-" + UUID.randomUUID())));
            }
            if (Files.size(output) > 64L * 1024 * 1024) throw new IOException("ZIP exceeds 64 MiB");
            complete = true;
            return output;
        } catch (UncheckedIOException | IllegalArgumentException failure) {
            throw new IOException("Could not export current profile", failure);
        } finally {
            if (!complete) Files.deleteIfExists(output);
        }
    }

    private static String color(int value) {
        return String.format(Locale.ROOT, "#%06X", value & 0xffffff);
    }

    private static byte[] json(Object value) {
        return GSON.toJson(value).getBytes(StandardCharsets.UTF_8);
    }

    private static void copy(ZipOutputStream zip, Path root, String id, String local, JsonArray credits, AssetFiles.Budget budget)
            throws IOException {
        boolean sprite = SpriteLibrary.isSpriteId(id);
        if (!sprite && !EffectLibrary.isFileId(id)) throw new IOException("Invalid artwork ID: " + id);
        String base = PackReferences.base(id);
        String role = base.substring(base.indexOf(':') + 1, base.indexOf('/'));
        String stem = base.substring(base.indexOf('/') + 1);
        String kind = sprite ? "sprites" : "effects";
        Path parent = root.resolve(role).resolve(kind);
        if (!Files.isDirectory(parent.getParent(), NOFOLLOW_LINKS) || !Files.isDirectory(parent, NOFOLLOW_LINKS))
            throw new IOException("Missing artwork directory: " + id);
        String target = role + "/" + kind + "/" + local.substring(local.indexOf('/') + 1);
        Path directory = parent;
        if (sprite) {
            directory = parent.resolve(stem);
            if (!Files.isDirectory(directory, NOFOLLOW_LINKS)) throw new IOException("Missing sprite: " + id);
            var sheet = SpriteLibrary.files(directory, budget, 0);
            if (sheet == null || !PackReferences.unchanged(id, sheet.fingerprint())) throw new IOException("Reload sprite: " + id);
            add(zip, target + "/" + filename(sheet.image()), sheet.png());
            if (sheet.descriptor() != null) add(zip, target + "/" + filename(sheet.descriptor()), sheet.json());
        } else {
            byte[] bytes = budget.read(parent.resolve(stem + ".json"), 64 * 1024);
            if (!PackReferences.unchanged(id, PackReferences.digest(bytes))) throw new IOException("Reload effect: " + id);
            add(zip, target + ".json", bytes);
        }
        String prefix = "licenses/" + target + "/";
        copyCredits(zip, directory, prefix, credits, budget);
        copyCredits(zip, root, prefix + "pack/", credits, budget);
        if (root.getFileSystem() != FileSystems.getDefault()) {
            Path outer = root.getRoot();
            if (!root.equals(outer)) copyCredits(zip, outer, prefix + "archive/", credits, budget);
            // A previously shared pack stores credits alongside each dependency.
            Path prior = root.resolve("licenses/" + role + "/" + kind + "/" + stem);
            for (String part : new String[]{"", "pack/", "archive/"}) {
                Path folder = prior.resolve(part);
                if (Files.isDirectory(folder)) copyCredits(zip, folder, prefix + part, credits, budget);
            }
        }
    }

    private static void copyCredits(ZipOutputStream zip, Path directory, String prefix, JsonArray credits, AssetFiles.Budget budget)
            throws IOException {
        try (var files = Files.list(directory)) {
            for (var path : files.filter(p -> CREDIT.matcher(p.getFileName().toString()).matches()).toList()) {
                if (!Files.isRegularFile(path, NOFOLLOW_LINKS)) continue;
                String name = prefix + path.getFileName();
                add(zip, name, budget.read(path, 1024 * 1024));
                credits.add(name);
            }
        }
    }

    private static String filename(String name) throws IOException {
        if (name.contains("\\") || name.contains("/") || name.contains(":")) throw new IOException("Invalid asset filename");
        return name;
    }

    private static void add(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    private PackExporter() {}
}

package dev.goldeneggovo.xporbtrails;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

final class EffectLibrary {
    private static final String EXAMPLE = "twin-orbit.json";
    private static final int MAX_FILE_BYTES = 64 * 1024;
    private static final int MAX_EFFECTS = 512;
    private static final Pattern FILE_ID = Pattern.compile("file:(orb|pickup)/[a-z0-9_-]{1,64}" + PresetPacks.ID_SUFFIX);
    private final Path directory;
    private final Map<String, String> fingerprints = new TreeMap<>();
    private volatile RoleAssets<CustomEffect> assets = new RoleAssets<>(Map.of());

    EffectLibrary(Path directory) {
        this.directory = directory;
    }

    static boolean isFileId(String id) {
        return id != null && FILE_ID.matcher(id).matches();
    }

    Map<String, CustomEffect> effects() {
        return assets.all;
    }

    Map<String, CustomEffect> effects(AssetRole role) {
        return assets.forRole(role);
    }

    synchronized int reload() {
        return reload(Map.of());
    }

    synchronized int reload(Map<String, PresetPacks.Source> packed) {
        Map<String, PresetPacks.Source> files;
        try {
            files = AssetFiles.find(directory, "effects", EXAMPLE);
            files.putAll(packed);
        } catch (IOException | UncheckedIOException exception) {
            PackDiagnostics.warn("Could not read effect directories in " + directory + ": " + exception.getMessage());
            return 1;
        }
        int errors = 0;
        Map<String, CustomEffect> loaded = new TreeMap<>();
        assets.all.forEach((id, effect) -> {
            if (PackReferences.unreadable(id)) loaded.put(id, effect);
        });
        var budget = new AssetFiles.Budget(MAX_EFFECTS - loaded.size(), 8);
        for (var entry : files.entrySet().stream().sorted(PresetPacks.Source.ORDER).toList()) {
            String id = entry.getKey();
            try {
                Path file = entry.getValue().open();
                String filename = file.getFileName().toString();
                String stem = filename.substring(0, filename.length() - ".json".length());
                if (stem.contains(":") || !isFileId(id)) throw new IOException("Expected a filename matching [a-z0-9_-]{1,64}.json");
                byte[] bytes = budget.read(file, MAX_FILE_BYTES);
                String fingerprint = PackReferences.digest(bytes);
                CustomEffect effect = fingerprint.equals(fingerprints.get(id)) ? assets.all.get(id) : read(bytes, file, stem);
                loaded.put(id, effect);
                fingerprints.put(id, fingerprint);
                PackReferences.track(id, fingerprint);
            } catch (IOException | UncheckedIOException exception) {
                CustomEffect previous = loaded.size() < MAX_EFFECTS ? assets.all.get(id) : null;
                if (previous != null) loaded.put(id, previous);
                PackDiagnostics.warn(entry.getValue().label() + ": " + exception.getMessage()
                        + (previous == null ? " (skipped)" : " (using previous effect)"));
                errors++;
            }
        }
        fingerprints.keySet().retainAll(loaded.keySet());
        assets = new RoleAssets<>(loaded);
        return errors;
    }

    private static CustomEffect read(byte[] bytes, Path file, String stem) throws IOException {
        var reader = new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8.newDecoder());
        String role = file.getParent().getParent().getFileName().toString();
        return CustomEffect.read(reader, stem, "effect.xporbtrails." + role + "." + stem, "effect.xporbtrails." + stem);
    }
}

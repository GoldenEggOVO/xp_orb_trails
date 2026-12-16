package dev.goldeneggovo.xporbtrails;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import net.minecraft.network.chat.Component;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

final class FileTrailStyles {
    record Style(String name, String nameKey, TrailConfig.SavedProfile settings, String pack, String source, boolean stale) {
        Component displayName() {
            var label = nameKey == null ? Component.literal(name) : Component.translatableWithFallback(nameKey, name);
            return pack == null ? label : label.append(" · " + pack);
        }
    }

    private static final String RESOURCES = "/assets/xporbtrails/profiles/";
    private static final int MAX_PROFILES = 512;
    private static final Pattern RGB = Pattern.compile("#[0-9a-fA-F]{6}");
    private final Path directory;
    private final Supplier<TrailConfig> defaults;
    private List<Style> styles = List.of();

    FileTrailStyles(Path assetDirectory, Supplier<TrailConfig> defaults) {
        directory = assetDirectory.resolve("profiles");
        this.defaults = defaults;
    }

    List<Style> styles() {
        return styles;
    }

    int reload() {
        return reload(List.of());
    }

    int reload(List<PresetPacks.Profile> packed) {
        long started = System.nanoTime();
        int errors = 0;
        try {
            Files.createDirectories(directory);
            AssetFiles.installTemplates(directory, directory.resolve(".installed"), RESOURCES);
            ProfileUpgrades.retireProfiles(directory);
        } catch (IOException | UncheckedIOException exception) {
            PackDiagnostics.warn("Could not install bundled trail profiles: " + exception.getMessage());
            errors++;
        }
        var profiles = new ArrayList<PresetPacks.Profile>();
        try {
            for (Path file : jsonFiles(directory)) {
                profiles.add(new PresetPacks.Profile(new PresetPacks.Source(file), null, Map.of(), "profiles/" + file.getFileName()));
            }
        } catch (IOException | UncheckedIOException exception) {
            PackDiagnostics.warn("Could not read trail profiles directory " + directory + ": " + exception.getMessage());
            return errors + 1;
        }
        profiles.addAll(packed);
        var previous = new HashMap<String, Style>();
        var loaded = new ArrayList<Style>();
        for (var style : styles) {
            previous.put(style.source, style);
            if (style.pack != null && PackReferences.unreadablePack(style.pack)) {
                loaded.add(new Style(style.name, style.nameKey, style.settings, style.pack, style.source, true));
            }
        }
        var budget = new AssetFiles.Budget(MAX_PROFILES - loaded.size(), 16);
        for (var profile : profiles) {
            String label = profile.file().label();
            try {
                var style = read(profile, budget);
                loaded.add(style);
                for (String warning : AdvancedSettings.warnings(style.settings.advanced)) {
                    PackDiagnostics.warn(label + ": " + warning);
                }
            } catch (IOException | UncheckedIOException | IllegalArgumentException exception) {
                var old = loaded.size() < MAX_PROFILES ? previous.get(profile.source()) : null;
                if (old != null) loaded.add(new Style(old.name, old.nameKey, old.settings, profile.pack(), old.source, true));
                PackDiagnostics.warn(label + ": " + exception.getMessage() + (old != null ? " (using previous profile)" : " (skipped)"));
                errors++;
            }
        }
        styles = List.copyOf(loaded);
        LoggerFactory.getLogger("XP Orb Trails").debug("Read {} profiles in {} ms", profiles.size(), (System.nanoTime() - started) / 1e6);
        return errors;
    }

    static List<Path> jsonFiles(Path directory) throws IOException {
        try (var entries = Files.list(directory)) {
            return entries.filter(path -> path.getFileName().toString().endsWith(".json"))
                    .filter(path -> Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS))
                    .sorted(Comparator.comparing(Path::getFileName)).toList();
        }
    }

    private Style read(PresetPacks.Profile profile, AssetFiles.Budget budget) throws IOException {
        Path file = profile.file().open();
        var references = profile.references();
        byte[] bytes = budget.read(file, 1024 * 1024);
        TrailConfig config = defaults.get();
        String filename = file.getFileName().toString();
        String stem = filename.substring(0, filename.length() - ".json".length());
        String name = stem;
        String nameKey = null;
        Set<String> seen = new HashSet<>();
        try (JsonReader json = new JsonReader(new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8.newDecoder()))) {
            json.setStrictness(Strictness.STRICT);
            expect(json, JsonToken.BEGIN_OBJECT);
            json.beginObject();
            while (json.hasNext()) {
                String field = json.nextName();
                if (!seen.add(field)) throw new IOException("Duplicate field " + field);
                switch (field) {
                    case "version" -> integer(json, 1, 1);
                    case "name" -> name = string(json).strip();
                    case "advanced" -> {
                        expect(json, JsonToken.BEGIN_OBJECT);
                        try {
                            config.advanced = com.google.gson.JsonParser.parseReader(json).getAsJsonObject();
                            ProfileUpgrades.removeRetiredEffects(config.advanced);
                            AdvancedSettings.validate(config.advanced);
                        } catch (com.google.gson.JsonParseException | IllegalArgumentException invalid) {
                            throw new IOException(invalid.getMessage(), invalid);
                        }
                    }
                    case "nameKey" -> nameKey = string(json).strip();
                    case "colorMode" -> config.colorMode = choice(json, List.of("solid", "gradient", "rainbow"));
                    case "startColor" -> config.startColor = color(json);
                    case "endColor" -> config.endColor = color(json);
                    case "gradientStops" -> config.gradientStops = gradientStops(json);
                    case "rainbowSpeed" -> config.rainbowSpeed = number(json, SettingRange.RAINBOW_SPEED);
                    case "width" -> config.width = number(json, SettingRange.WIDTH);
                    case "crossSectionSides" -> config.crossSectionSides = integer(json, SettingRange.CROSS_SECTION_SIDES);
                    case "crossSectionRadii" -> config.crossSectionRadii = CrossSectionRadii.readProfile(json);
                    case "customCrossSectionEnabled" -> config.customCrossSectionEnabled = bool(json);
                    case "tailWidthScale" -> config.tailWidthScale = number(json, SettingRange.TAIL_WIDTH_SCALE);
                    case "middleWidthScale" -> config.middleWidthScale = number(json, SettingRange.MIDDLE_WIDTH_SCALE);
                    case "headWidthScale" -> config.headWidthScale = number(json, SettingRange.HEAD_WIDTH_SCALE);
                    case "lifetimeSeconds" -> config.lifetimeSeconds = number(json, SettingRange.LIFETIME_SECONDS);
                    case "pickupFadeSeconds" -> config.pickupFadeSeconds = number(json, SettingRange.PICKUP_FADE_SECONDS);
                    case "effectStrength" -> config.effectStrength = number(json, SettingRange.EFFECT_STRENGTH);
                    case "additiveGlow" -> config.additiveGlow = bool(json);
                    case "motionShift" -> config.motionShift = number(json, SettingRange.MOTION_SHIFT);
                    case "cameraPush" -> config.cameraPush = number(json, SettingRange.CAMERA_PUSH);
                    case "smoothFlow" -> config.smoothFlow = number(json, SettingRange.SMOOTH_FLOW);
                    case "pickupFlash" -> config.pickupFlash = bool(json);
                    case "pickupFlashStyle" -> config.pickupFlashStyle = effect(json, AssetRole.PICKUP);
                    case "pickupFlashStrength" -> config.pickupFlashStrength = number(json, SettingRange.PICKUP_FLASH_STRENGTH);
                    case "pickupFlashSeconds" -> config.pickupFlashSeconds = number(json, SettingRange.PICKUP_FLASH_SECONDS);
                    case "pickupFlashSize" -> config.pickupFlashSize = number(json, SettingRange.PICKUP_FLASH_SIZE);
                    case "flightPulse" -> config.flightPulse = bool(json);
                    case "flightEffect" -> config.flightEffect = effect(json, AssetRole.ORB);
                    case "showVanillaOrb" -> config.showVanillaOrb = bool(json);
                    case "orbScale" -> config.orbScale = number(json, SettingRange.ORB_SCALE);
                    case "trailSpriteMode" -> config.trailSpriteMode = choice(json, List.of("stamps", "ribbon"));
                    case "fixedStamps" -> config.fixedStamps = bool(json);
                    case "ribbonMapping" -> config.ribbonMapping = choice(json, TrailConfig.RIBBON_MAPPINGS);
                    case "ribbonRepeatLength" -> config.ribbonRepeatLength = number(json, SettingRange.RIBBON_REPEAT_LENGTH);
                    case "stampSpacing" -> config.stampSpacing = number(json, SettingRange.STAMP_SPACING);
                    case "stampScale" -> config.stampScale = number(json, SettingRange.STAMP_SCALE);
                    case "trailSprite" -> {
                        String id = string(json);
                        if (!TrailConfig.validTrailArtwork(id)) throw new IOException("trailSprite must be none, body, or sprite:trail/<id>");
                        config.trailSprite = id;
                    }
                    case "pulseSpeed" -> config.pulseSpeed = number(json, SettingRange.PULSE_SPEED);
                    case "shardCount" -> config.shardCount = integer(json, SettingRange.SHARD_COUNT);
                    case "spiralTurns" -> config.spiralTurns = number(json, SettingRange.SPIRAL_TURNS);
                    default -> throw new IOException("Unknown style field " + field);
                }
            }
            json.endObject();
            expect(json, JsonToken.END_DOCUMENT);
        }
        if (!seen.contains("version")) throw new IOException("Missing required field version (expected 1)");
        if (!references.isEmpty()) {
            if (seen.contains("advanced")) PresetPacks.bindArtwork(config.advanced, references);
            if (seen.contains("flightEffect")) config.flightEffect = references.getOrDefault(config.flightEffect, config.flightEffect);
            if (seen.contains("pickupFlashStyle")) config.pickupFlashStyle = references.getOrDefault(config.pickupFlashStyle, config.pickupFlashStyle);
            if (seen.contains("trailSprite")) config.trailSprite = references.getOrDefault(config.trailSprite, config.trailSprite);
        }
        if (name.isBlank()) throw new IOException("Style name must contain visible text");
        if (nameKey != null && nameKey.isBlank()) throw new IOException("Style nameKey must contain visible text");
        config.resolveCrossSection(seen.contains("crossSectionSides"), seen.contains("crossSectionRadii"),
                seen.contains("customCrossSectionEnabled"));
        nameKey = AssetNames.translationKey(seen.contains("name") ? name : null, nameKey,
                "screen.xporbtrails.profile." + stem);
        return new Style(name, nameKey, new TrailConfig.SavedProfile(name, config), profile.pack(), profile.source(), false);
    }

    private static int[] gradientStops(JsonReader json) throws IOException {
        expect(json, JsonToken.BEGIN_ARRAY);
        int[] colors = new int[8];
        int count = 0;
        json.beginArray();
        while (json.hasNext()) {
            if (count == colors.length) throw new IOException("gradientStops accepts at most eight colors");
            colors[count++] = color(json);
        }
        json.endArray();
        return Arrays.copyOf(colors, count);
    }

    private static int color(JsonReader json) throws IOException {
        String value = string(json);
        if (!RGB.matcher(value).matches()) throw new IOException(json.getPreviousPath() + " must be a #RRGGBB color");
        return Integer.parseInt(value.substring(1), 16);
    }

    private static String choice(JsonReader json, List<String> choices) throws IOException {
        String value = string(json);
        if (!choices.contains(value)) throw new IOException(json.getPreviousPath() + " must be one of " + choices);
        return value;
    }

    private static String effect(JsonReader json, AssetRole role) throws IOException {
        String value = string(json);
        if (!"none".equals(value) && !TrailConfig.isExternalEffect(value, role)) {
            throw new IOException(json.getPreviousPath() + " must reference a compatible effect or sprite");
        }
        return value;
    }

    private static String string(JsonReader json) throws IOException {
        expect(json, JsonToken.STRING);
        return json.nextString();
    }

    private static boolean bool(JsonReader json) throws IOException {
        expect(json, JsonToken.BOOLEAN);
        return json.nextBoolean();
    }

    private static double number(JsonReader json, SettingRange range) throws IOException {
        return number(json, range.min(), range.max());
    }

    private static int integer(JsonReader json, SettingRange range) throws IOException {
        return integer(json, (int) range.min(), (int) range.max());
    }

    private static double number(JsonReader json, double min, double max) throws IOException {
        expect(json, JsonToken.NUMBER);
        double value = json.nextDouble();
        if (value < min || value > max) throw new IOException(json.getPreviousPath() + " must be between " + min + " and " + max);
        return value;
    }

    private static int integer(JsonReader json, int min, int max) throws IOException {
        expect(json, JsonToken.NUMBER);
        int value;
        try {
            value = new BigDecimal(json.nextString()).intValueExact();
        } catch (NumberFormatException | ArithmeticException exception) {
            throw new IOException(json.getPreviousPath() + " must be an integer");
        }
        if (value < min || value > max) {
            String range = min == max ? String.valueOf(min) : "between " + min + " and " + max;
            throw new IOException(json.getPreviousPath() + " must be " + range);
        }
        return value;
    }

    private static void expect(JsonReader json, JsonToken expected) throws IOException {
        if (json.peek() != expected) throw new IOException(json.getPath() + " expected " + expected + ", found " + json.peek());
    }
}

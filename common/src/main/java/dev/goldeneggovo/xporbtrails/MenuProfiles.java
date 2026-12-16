package dev.goldeneggovo.xporbtrails;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

final class MenuProfiles {
    private static final Gson GSON = new Gson();

    private MenuProfiles() {}

    static void apply(TrailConfig c, String id, TrailConfig.SavedProfile profile, boolean full) {
        boolean enabled = c.enabled;
        double renderRange = c.renderRange;
        int trailCap = c.trailCap;
        profile.applyTo(c);
        if (!full) {
            c.enabled = enabled;
            c.renderRange = renderRange;
            c.trailCap = trailCap;
        }
        c.activeProfileId = id;
        c.activeProfileDigest = digest(c);
        c.activeSourceDigest = digest(profile);
    }

    static void relink(TrailConfig c, PackReferences.Choice choice) {
        boolean pristine = !modified(c);
        var personal = c.savedProfiles.stream().filter(p -> c.activeProfileId.equals("personal/" + p.id))
                .findFirst().orElse(null);
        boolean sameSource = personal != null && !updated(c, personal);
        choice.apply(c);
        if (pristine) c.activeProfileDigest = digest(c);
        if (sameSource) c.activeSourceDigest = digest(personal);
        if (personal != null || c.activeProfileId.isEmpty()) return;

        var reverse = new java.util.HashMap<String, String>();
        choice.replacements().forEach((oldId, newId) -> reverse.put(newId, oldId));
        for (var entry : choice.replacements().entrySet()) {
            String previous = entry.getKey().substring(PackReferences.base(entry.getKey()).length());
            if (previous.isEmpty() || !c.activeProfileId.startsWith(previous.substring(1) + "/")) continue;
            String next = entry.getValue().substring(PackReferences.base(entry.getValue()).length() + 1)
                    + c.activeProfileId.substring(previous.length() - 1);
            for (var style : XpOrbTrailsClient.fileStyles()) {
                if (!next.equals(style.source())) continue;
                var comparable = new TrailConfig.SavedProfile();
                comparable.copySettings(style.settings());
                PackReferences.replace(comparable, reverse);
                if (!updated(c, comparable)) c.activeSourceDigest = digest(style.settings());
                if (c.favoriteProfiles.remove(c.activeProfileId) && !c.favoriteProfiles.contains(next))
                    c.favoriteProfiles.add(next);
                c.activeProfileId = next;
                return;
            }
        }
    }

    static boolean modified(TrailConfig c) {
        return !digest(c).equals(c.activeProfileDigest);
    }

    static boolean updated(TrailConfig c, TrailConfig.SavedProfile source) {
        return !digest(source).equals(c.activeSourceDigest);
    }

    // Exclude names, IDs, libraries, and the digests themselves. Compare the two snapshots
    // independently because applying appearance only intentionally preserves three settings.
    private static String digest(ProfileSettings settings) {
        return PackReferences.digest(GSON.toJson(settings, ProfileSettings.class).getBytes(StandardCharsets.UTF_8));
    }

    static Runnable snapshot(TrailConfig c) {
        var previous = new TrailConfig.SavedProfile("", c);
        String id = c.activeProfileId, applied = c.activeProfileDigest, source = c.activeSourceDigest;
        return () -> {
            c.copySettings(previous);
            c.activeProfileId = id;
            c.activeProfileDigest = applied;
            c.activeSourceDigest = source;
        };
    }

    static void applyPalette(TrailConfig c, TrailConfig.SavedPreset preset) {
        c.colorMode = preset.colorMode;
        c.startColor = preset.startColor;
        c.endColor = preset.endColor;
        c.gradientStops = preset.gradientStops.clone();
    }

    static int[] swatches(TrailConfig.SavedPreset preset) {
        if ("solid".equals(preset.colorMode)) return new int[]{preset.startColor};
        var palette = new TrailConfig();
        applyPalette(palette, preset);
        int[] strip = new int[36];
        for (int i = 0; i < strip.length; i++) {
            strip[i] = TrailEffects.colorAt(palette, Math.clamp((i - 4) / 27.0, 0, 1), 0, .88F);
        }
        return strip;
    }

    static String fileName(String source) {
        return source.substring(source.lastIndexOf('/') + 1);
    }

    static boolean matches(String query, String... fields) {
        if (query.isBlank()) return true;
        String needle = query.strip().toLowerCase(Locale.ROOT);
        for (String field : fields) {
            if (field != null && field.toLowerCase(Locale.ROOT).contains(needle)) return true;
        }
        return false;
    }
}

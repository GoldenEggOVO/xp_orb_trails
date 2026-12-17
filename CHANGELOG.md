# Changelog

## 2.2.0 — Minecraft 26.1–26.1.2, 26.2, 26.3 and 26.4

- Added **Minecraft 26.4** support for Fabric, Forge and NeoForge. Updated trail rendering, sprite textures, menu previews, pickup detection and sound reactions. Existing 2.2.0 profiles and artwork work without conversion.
- Revisit Standard, Animated Rainbow, Comet Pennant and Starfall with new trails and pickups. Six standalone flash styles also have new animations. Existing local files stay intact.
- Try all 24 redesigned profiles in the optional [Effect Collection](examples/2.2.0example/). Compare [in-game recordings](https://goldeneggovo.github.io/xp_orb_trails/wiki/gallery/) with the previous looks.
- Search and favorite profiles, track local edits and apply just the appearance of a saved profile.
- Export a profile with a list of required files or include artwork and licenses with permission. Packs can declare a stable ID in `pack.json`.
- Relink missing artwork, inspect file diagnostics and keep the last valid profile while editing. An invalid effect no longer clears unrelated settings.
- Cancel color edits, undo changes, save the color mode and preview without writing to disk. Failed saves keep the draft open.
- Keep profile pickup effects when disabling the extra flash. See which settings a profile controls.
- Preserve fading trails, match trail colors and strength more consistently, and share rendering capacity across nearby orbs.
- Reduce hidden relief faces, reuse unchanged sprite sheets and sort translucent artwork together.

## 2.1.0 — Minecraft 26.3

- Install a creator’s ZIP from **Profiles → Open Packs Folder** and reload files. Each pack can share its profiles and artwork together.
- Try the optional **Effect Collection** with 24 profiles, including Butterfly Homecoming, River Procession and Surface Prints. Create animated bodies, variable trail geometry, terrain-aware pickup particles and light or heat effects.
- Built-in profiles and artwork now have English and Simplified Chinese names. Find the ZIP installation guide, versioned examples and bilingual player wiki from the README.
- Keep active effects continuous during server clock corrections. Fix stale pickup flashes after switching styles, missing default artwork in custom packs, menu scrollbar dragging and cleanup of scene textures.

## 2.0.0 — Minecraft 26.3

- Customize orb bodies, trails and pickup effects independently. Load editable JSON animations, PNG sprites and file profiles from the in-game menu.
- Add textured ribbons with five mapping modes, fixed stamps, orb afterimages and custom cross-sections. Starfall demonstrates particle emission, physics and a five-point trail.
- Organize settings into General, Trail, Pickup, Orb Body and Profiles. The preview can replay the full flight and pickup.
- Keep untracked experience orbs visible when replacement artwork is selected. Recover cleanly when an edited gradient contains an invalid entry.
- Read settings from `config/xp_orb_trails.json` and assets from `config/xp_orb_trails/`. Version 2.0 starts with fresh defaults when only older configuration paths exist.

## 1.4.1 — Minecraft 26.3

- Draw trails after final world composition so shader packs do not overwrite them.
- Share the rendering hook across all loaders while preserving depth occlusion.

## 1.4.0 — Minecraft 26.3

- Reduce repeated calculations while generating trail meshes and smoothing trail points.
- Trim excess trail history in a single operation while retaining the latest points.
- Add regression checks for trail history limits, point timing, and smooth movement.


## 1.3.0 — Minecraft 26.3

- Add Forge and NeoForge client support alongside Fabric.
- Open trail settings from the Forge and NeoForge Mods screens or the existing key binding.
- Share configuration, menus, translations, and trail logic across loader modules.
- Preserve existing settings, saved colors, and profiles when changing loaders.
- Keep camera transforms active when drawing trails on Forge and NeoForge.

NeoForge 26.3 is tested with the 26.3.0.52-beta loader.

## 1.2.0 — Minecraft 26.3

- Group overall effects under Common and all pickup flash controls under Appearance, with matching page resets.
- Clarify the Motion and Position section and Profiles tab labels.
- Move trail disappearance fading to Common trail settings and clarify its label.
- Repair non-finite numeric values in configuration files and saved profiles before saving.
- Show a ribbon or polygon diagram for the selected cross-section in the preview.
- Match preview pickup flash timing to the configured in-game duration.
- Keep the enabled state, render range, and trail limit when applying built-in appearance presets.
- Preserve full configuration restoration for saved custom profiles.
- Replay the pickup flash immediately in the preview.
- Rename and overwrite saved color pairs, including when all 12 slots are full.
- Use `fabric-<mod-version>+<minecraft-version>` for release names and JAR filenames.

## 1.1.2 — Minecraft 26.3

- Trigger pickup flashes from vanilla pickup packets, including stationary and partially collected orbs.
- Avoid false pickup flashes when nearby orbs disappear for other reasons.
- Sort ordinary alpha-blended trail and flash quads back-to-front using vanilla vertex sorting.

- Stream trail meshes through reusable ring buffers and cache circular cross-section directions.
- Avoid copying control-point lists and pre-size curve sample buffers.
- Choose unused automatic names for saved colors and profiles after deletion.
- Refresh menu sections and deletion confirmations without unnecessary configuration writes.

## 1.1.1 — Minecraft 26.3

- Add a cross-section slider from a camera-facing ribbon (2 sides) to a round approximation (32 sides).
- Default new configurations to a 2-sided ribbon with a trail width of 0.1; preserve existing settings.
- Save cross-section choices in custom profiles and restore them when applying a profile.
- Restore saved color deletion with confirmation, including when all 12 slots are full.
- Show a single swatch on individual color buttons.

- Reorganize settings into scrollable Common, Appearance, Advanced, and My Profiles pages.
- Replace cycling presets with selection lists and collapse advanced detail controls.
- Merge opacity and glow strength into Effect Strength, preserving existing configurations and profiles.
- Make pickup flash size independent of trail width and show a live preview in wide windows.

- Keep trails continuous when the number of experience orbs exceeds the trail limit.
- Skip distant orbs before tracking and release their trail slots when they leave range.
- Clear trails when disabled, when changing worlds, and when disconnecting.
- Restore the pickup flash style when resetting the pickup settings page.
- Fit the color picker controls within smaller windows and larger GUI scales.

## 1.1.0 — Minecraft 26.3

- Update Minecraft compatibility to 26.3, with Fabric API 0.161.0+26.3 and
  Mod Menu 21.0.0 integration.
- Adapt trail rendering to RenderPearl and draw after the terrain render pass closes.
- Keep the existing trail features, settings, profiles, and translations.
- Organize source branches by Minecraft version and remove GitHub Actions workflows.

## 1.0.1 — Minecraft 26.2

- Restore the complete settings UI in the release JAR. Trail settings can be
  edited using Mod Menu's Config button or the Open Trail Settings key binding.
- Make built-in color presets follow Minecraft's selected language, with English
  as the fallback. New preset and profile names use the language selected when
  they are created.
- Standardize author credits and the Java package namespace on GoldenEggOVO.
- Verify settings classes, Mod Menu integration, and translations in the release JAR.

## 1.0.0 - 2026-08-31

First public release for Minecraft 26.2.

- Add smooth, interpolated three-dimensional trails to moving experience orbs.
- Add solid, gradient, and animated rainbow color modes with an in-game color picker.
- Add separate head, middle, and tail widths with ready-made shape presets.
- Add adjustable lifetime, smoothing, opacity, glow, motion shift, camera push,
  render distance, pickup fading, and performance limits.
- Add optional soft, star, and ring pickup flashes with conservative defaults.
- Add built-in presets and named custom profiles with rename, overwrite, and
  guarded deletion controls.
- Add a standalone animated preview window and immediate in-game feedback.
- Add complete Simplified Chinese and English translations.
- Add safe configuration recovery, malformed-file backups, and atomic saving.
- Add Mod Menu integration and a configurable settings keybind.

# Contributing

XP Orb Trails supports Fabric, Forge, and NeoForge on the client only.
Choose the Minecraft branch matching your target from `26.4`, `26.3`, `26.2`, or `26.1`.
Apply shared fixes to all supported branches, adapt Minecraft APIs separately, and
verify each loader before calling a shared change complete.

## Source layout

```text
common/src/main/java/       Shared settings, menus, geometry, rendering, and mixins
common/src/main/resources/  Shared mixin configuration, icon, and language files
common/src/test/            Configuration and persistence regression tests
common/src/clientTest/      Packaged client probe shared by Forge and NeoForge
fabric/src/main/           Fabric entry point, Mod Menu integration, metadata
fabric/src/gametest/       Fabric client regressions
forge/src/main/            Forge entry point, render hooks, metadata
forge/src/clientTest/      Forge test entry point and metadata
neoforge/src/main/         NeoForge entry point and metadata
neoforge/src/clientTest/   NeoForge test entry point and metadata
gradle/wrapper/            Reproducible Gradle wrapper
```

Each loader compiles the common sources against its Minecraft environment.
Common runtime code must not import loader-specific APIs. Platform entry points
supply the configuration directory, events, key binding, and settings-screen
factory. User-facing text uses matching keys in `en_us.json` and `zh_cn.json`.
Each Minecraft branch retains its own render backend and API types.

After editing wiki CSS or JavaScript, run `python gradle/wiki_assets.py` and commit both updated HTML files. Use `python gradle/wiki_assets.py --check` to verify their cache keys without writing files.

## Build and validation

Use JDK 25 and the checked-in wrapper (`gradlew.bat` on Windows):

```sh
./gradlew build
./gradlew -Ploaders=fabric build
./gradlew -Ploaders=forge build
./gradlew -Ploaders=neoforge build
```

The default build includes all loaders. Each platform's `verifyReleaseJar`
checks shared classes, mixins, translations, license, expanded metadata,
platform entry points, and exclusion of test classes and other loaders.
JUnit results are in `common/build/reports/tests/test/`; installable JARs are
in `<loader>/build/libs/`. Do not install source or client-test JARs.
Forge's launcher may provision an additional Java toolchain; the mod and
Minecraft use Java 25.

Run the local verification matrix with Python 3.10 or later. Pass any number of checkout paths, or omit them to check this checkout.

```sh
python gradle/verify.py
python gradle/verify.py ../mc-26.1 ../mc-26.2 ../mc-26.3 ../mc-26.4 --offline
```

Each checkout writes logs and `results.json` to `build/verification/`. A skipped graphical check is listed separately. Add `--clients` only in disposable checkouts with the probe worlds below. This option launches Minecraft and replaces Fabric test runs. For each preconfigured shader state, run separately with `--shader-mods /path/to/mods --expect-shaders true` or `false`. Check the reported scene name and receipt.

Ordinary tests compare the committed example ZIPs with fresh archives under `build/examples/`. After editing the sources intentionally, run `./gradlew effectCollection220Zip effectCollectionZip spriteExamplesZip` to refresh the tracked archives and review the diff.

Run individual graphical client checks separately:

```sh
./gradlew -Ploaders=fabric -PclientTests :fabric:runClientGameTest
./gradlew -Ploaders=forge -PclientTests :forge:runClientTestClient
./gradlew -Ploaders=neoforge -PclientTests :neoforge:runClientProbe
```

If Vulkan reports `VK_ERROR_DEVICE_LOST` when the automated Fabric test resizes the game window, rerun `:fabric:runClientGameTest` with `-PclientTestOpenGL`. This affects only that test launch. Keep the default backend for the fixed-size world and gallery checks.

Forge/NeoForge probes load the packaged mod JAR. Prepare a disposable world at
`<loader>/build/run/clientProbe/saves/Probe World`, disable `pauseOnLostFocus`
in that run's options, and seed `config/xp_orb_trails.json` with width `0.42`
and a saved color named `Existing`. The initial probe checks loader settings
factories, the key binding, English/Chinese menus, page resets, real pickup
packets, disappearance without pickup, cleanup, and rendered trail pixels
for 2/3/8/32 sides in both blend modes. It saves a color and profile before exit.
Run again with `-PprobeRestart` to verify persisted settings. Inspect
`probe-result.json` and `probe-restart.json`: a successful process exit alone
does not prove the probe passed. Test code is excluded from installable JARs.

Fabric checks additionally cover color/profile management, keyboard scrolling,
small and wide layouts, trail limits, and geometry fingerprints. The full run
saves a restart fixture. Run the Fabric
test again with JVM property `-Dxporb.probeRestart=true` (for example via
`JAVA_TOOL_OPTIONS`) and `-x :fabric:deleteGameTestRunDir` to check the saved
width, colors, and profiles at startup. Excluding that cleanup task preserves
the prior run's configuration and screenshots for this restart check.
Screenshots and automation do not replace human in-game acceptance of appearance and feel.
Use a separate Minecraft instance for testing; keep player data out of Git.

For shader regressions, place matching Iris and Sodium JARs in a separate directory.
Put the shader pack in `fabric/build/run/clientGameTest/shaderpacks/` and configure
`config/iris.properties` in that disposable run directory. Then run:

```sh
./gradlew -Ploaders=fabric -PclientTests -I gradle/shader-probe.gradle -PshaderProbeMods=/path/to/shader-mods -PexpectShaders=true :fabric:runClientGameTest -x :fabric:deleteGameTestRunDir
```

Repeat with shaders disabled in Iris and `-PexpectShaders=false`. The probe verifies
the actual Iris state, visible trail pixels in both blend modes, and wall occlusion.
Shader mods are only loaded into this optional test run.

## Releases

1. Update version, dependencies, README, and changelog on the Minecraft branch.
2. Build all loaders, inspect metadata, and complete client acceptance.
3. Commit and push verified source only when authorized.
4. Publish one release per mod version with tag/title `v<mod-version>`.
   Attach all supported loader and Minecraft builds as
   `xp_orb_trails-<loader>-<mod-version>+<minecraft-version>.jar`.
   Use the default Minecraft branch for the release tag; other Minecraft sources
   remain on their version branches. Preserve existing tags unless their removal
   is explicitly requested.
5. Download published JARs and compare SHA-256 with local builds.

Metadata uses the semantic version `2.2.0+mc26.4`; the loader prefix belongs
in JAR filenames. Release names and tags contain only the mod version. Minecraft
branches may share a mod version. On Modrinth, select the correct game version and loader as well.
Use Git and GitHub CLI for publishing. This repository has no Actions workflows.
Keep build output, runtime files, credentials, and local reports out of Git.

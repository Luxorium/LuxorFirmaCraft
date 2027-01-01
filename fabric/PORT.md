# LuxorFirmaCraft · Fabric 26.4.1

The Fabric port is based on TerraFirmaCraft 1.21.x at 897b733a4. It needs JDK 25, Python 3.10 or newer, Fabric Loader 0.20.1 and Fabric API 0.170.1+26.4.1. Run `./gradlew jar` from the Fabric directory. Build output is under `build/libs`. The original root build targets NeoForge.

## Source and data

The source of truth is the original `../src` tree. Keep the `tfc` namespace. Never install both mods together. `build.gradle` includes selected files unchanged. The deterministic scripts under `scripts/` adapt additional upstream classes in the Gradle build directory. Edit those scripts or the loader adapters under `src/main/java`. Do not hand-edit generated files.

- The native Field Guide reads original book data without Patchouli. Some pages describe features pending implementation.
- All 15 data managers load, reload and sync. `python3 scripts/validate_assets.py MINECRAFT_JAR` checks every model and texture reference after a build.
- Generated terrain, features and carvers run through the port's own code, so their upstream datapack entries are not registered. Add-ons that edit them need changes.
- Use fresh worlds for play. The 1.21.1 importer is experimental and can lose unsupported data. Never open an original save with this build.

## Alpha 7.4 changes

Devices, survival, the world and animals were compared with TFC line by line and corrected.

- Items stack by TFC weight. Ingots and logs stack to 16, most blocks to 32. Larger stacks in older worlds stay.
- Open barrels, crucibles, forges, lobster traps and poured glass show their contents.
- Leaves and distant water have their colors back. Sea animals no longer die after spawning.
- Molten metal sets fires, charcoal piles merge and bamboo grows slowly. Zombies no longer carry vanilla spears.

[7.3](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.7.3) made TFC water work with any shader pack. [7.2](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.7.2) fixed a crash near wolves and penguins. [7.1](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.7.1) added optional [JEI](https://modrinth.com/mod/jei), which needs Mezz Config. The + button needs JEI on the server too.

Known differences:

- The soundtrack stays out until its composer permits it. TFC's disc recipes are absent, and vanilla disc and jukebox recipes are untouched.
- Vanilla recipes added after 1.21.1 are off when they belong to a family TFC disables, such as copper tools.
- `enableForcedTFCGameRules` is off by default. Glow arrows are also tagged as arrows. Two advancements use corrected icons, because upstream's icons fail to load.
- All logs in a firepit show one burn stage. Wolves do not howl, because 26.4 has no such sound.
- Dispenser behaviors, some screens, block outlines, the world settings screen, EMI and Jade support are planned for Alpha 8.

## Release stages

- **Alpha** ports and connects the remaining upstream systems.
- **Beta** begins after gameplay coverage is complete. Focus on stability, multiplayer, performance, compatibility and fixes.
- **Release candidate** is planned after Beta. Check the exact proposed build with fresh and saved worlds, a dedicated server, and the supported rendering setup. Fix any blocking regressions and repeat those checks on the new candidate.
- **1.0.0** is reserved for a complete, stable Fabric 26.4.x port with documented compatibility, licensing and release artifacts. Only alphas publish automatically.

## Review

[Port plan](port-plan.csv) records 617 overlapping findings from 10 reviews, with source paths, dependencies and target APIs. P0 is the highest priority. A compiled bridge marks shared code that builds, with runtime behavior still unverified. Run `python3 scripts/inventory.py ..` for the baseline inventory.

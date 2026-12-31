# LuxorFirmaCraft · Fabric 26.4.1

The Fabric port is based on TerraFirmaCraft 1.21.x at ac809dfdb. It needs JDK 25, Python 3.10 or newer, Fabric Loader 0.20.1 and Fabric API 0.170.1+26.4.1. Run `./gradlew jar` from the Fabric directory. Build output is under `build/libs`. The original root build targets NeoForge.

## Source and data

The source of truth is the original `../src` tree. Keep the `tfc` namespace. Never install both mods together. `build.gradle` includes selected files unchanged. The deterministic scripts under `scripts/` adapt additional upstream classes in the Gradle build directory. Edit those scripts or the loader adapters under `src/main/java`. Do not hand-edit generated files.

- The native Field Guide reads original book data without Patchouli. Some pages describe features pending implementation.
- All 15 data managers load, reload and sync. `python3 scripts/validate_assets.py MINECRAFT_JAR` checks every model and texture reference after a build.
- Generated terrain, features and carvers run through the port's own code, so their upstream datapack entries are not registered. Add-ons that edit them need changes.
- Use fresh worlds for play. The 1.21.1 importer is experimental and can lose unsupported data. Never open an original save with this build.

## Alpha 7.3 changes

TFC water now works with shaders on any Iris shader pack, with no special pack or edits.

- Packs treat river, salt and spring water as water. TFC leaves, plants, soils, molten metal and torches get the effects of their vanilla counterparts. If a pack lists a TFC block itself, its choice wins.
- Different kinds of water join without a step or wall between them, with or without Sodium.

[Alpha 7.2](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.7.2) stopped a crash when a wolf or penguin came near a player.

[Alpha 7.1](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.7.1) added optional [JEI](https://modrinth.com/mod/jei) support.

- JEI shows TFC's crafting recipes and 25 device categories. It also needs Mezz Config.
- Clicking the arrow in a device screen opens its recipes. The + button moves ingredients in. On a server, + needs JEI there too.
- The mod sends TFC's recipes to players when they join, because Minecraft 26.4 no longer does.

[Alpha 7](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.7) finished the 156 items that Alpha 6 had only started.

Known differences:

- The soundtrack stays out until its composer permits it. TFC's disc recipes are absent, and vanilla disc and jukebox recipes are untouched.
- Vanilla recipes added after 1.21.1 are off when they belong to a family TFC disables, such as copper tools.
- `enableForcedTFCGameRules` is off by default. Glow arrows are also tagged as arrows. Two advancements use corrected icons, because upstream's icons fail to load.
- Some screens, block outlines, the world settings screen, EMI and Jade support are planned for Alpha 8.

## Release stages

- **Alpha** ports and connects the remaining upstream systems.
- **Beta** begins after gameplay coverage is complete. Focus on stability, multiplayer, performance, compatibility and fixes.
- **Release candidate** is planned after Beta. Check the exact proposed build with fresh and saved worlds, a dedicated server, and the supported rendering setup. Fix any blocking regressions and repeat those checks on the new candidate.
- **1.0.0** is reserved for a complete, stable Fabric 26.4.x port with documented compatibility, licensing and release artifacts. Only alphas publish automatically.

## Review

[Port plan](port-plan.csv) records 617 overlapping findings from 10 reviews, with source paths, dependencies and target APIs. P0 is the highest priority. A compiled bridge marks shared code that builds, with runtime behavior still unverified. Run `python3 scripts/inventory.py ..` for the baseline inventory.

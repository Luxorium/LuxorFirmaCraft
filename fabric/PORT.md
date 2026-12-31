# LuxorFirmaCraft · Fabric 26.4.1

The Fabric port is based on TerraFirmaCraft 1.21.x at ac809dfdb. It needs JDK 25, Python 3.10 or newer, Fabric Loader 0.20.1 and Fabric API 0.170.1+26.4.1. Run `./gradlew jar` from the Fabric directory. Build output is under `build/libs`. The original root build targets NeoForge.

## Source and data

The source of truth is the original `../src` tree. Keep the `tfc` namespace. Never install both mods together. `build.gradle` includes selected files unchanged. The deterministic scripts under `scripts/` adapt additional upstream classes in the Gradle build directory. Edit those scripts or the loader adapters under `src/main/java`. Do not hand-edit generated files.

- The native Field Guide reads original book data without Patchouli. Some pages describe features pending implementation.
- All 15 data managers have source adapters. The JAR includes 933 definition files. Thirteen managers have client sync codecs. Some references remain optional until the rest of the content is registered.
- Implemented subsets include regional terrain, rocks and ores, panning, tools, knapping, pottery, quern, kiln, casting, heat, food, thirst, calendar and climate. Device logic and native screens are incomplete.
- Agriculture, animals, wood, machinery, progression, physics, rendering and integrations still need work. Use fresh worlds only. There is no save migration.

## Alpha 6 changes

The survival HUD now uses TFC’s original health, hunger and thirst bars. The server sends the heat contribution to thirst. The native Field Guide has a two-page layout, category icons, descriptions, item illustrations and previews of supported structures. Unavailable items can have guide icons before they are playable. Some diagrams still use layer plans. Page breaks, entity previews and controls can differ from upstream.

Climate sampling now follows the upstream chunk interpolation order. Workers reuse immutable climate layers. For eight seeds, 2,048 RNG samples and 45,056 samples from 44 terrain noise functions matched the reference source. A separate 8,192-case check matched climate interpolation with fixed inputs. Full worlds still differ, including caves, fluids, surfaces and vegetation.

A disposable survival world on seed `129286` loaded on Vulkan with Sodium, Iris, Lithium, Distant Horizons and Complementary Unbound. The local check opened the guide, turned pages and knapped a stone axe head. Distant Horizons warns about the custom generator. Distant generation, mounted HUD, multiplayer and long sessions still need verification.

## Release stages

- **Alpha** ports and connects the remaining upstream systems.
- **Beta** begins after gameplay coverage is complete. Focus on stability, multiplayer, performance, compatibility and fixes.
- **Release candidate** is planned after Beta. Check the exact proposed build with fresh and saved worlds, a dedicated server, and the supported rendering setup. Fix any blocking regressions and repeat those checks on the new candidate.
- **1.0.0** is reserved for a complete, stable Fabric 26.4.x port with documented compatibility, licensing and release artifacts. Only alphas publish automatically.

## Review

[Port plan](port-plan.csv) records 617 overlapping findings from 10 reviews, with source paths, dependencies and target APIs. P0 is the highest priority. A compiled bridge marks shared code that builds, with runtime behavior still unverified. Run `python3 scripts/inventory.py ..` for the baseline inventory.

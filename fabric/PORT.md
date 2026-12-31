# LuxorFirmaCraft · Fabric 26.4.1

The Fabric port is based on TerraFirmaCraft 1.21.x at bf5646cdc. It needs JDK 25, Python 3.10 or newer, Fabric Loader 0.20.1 and Fabric API 0.170.1+26.4.1. Run `./gradlew jar` from the Fabric directory. Build output is under `build/libs`. The original root build targets NeoForge.

## Source and data

The source of truth is the original `../src` tree. Keep the `tfc` namespace. Never install both mods together. `build.gradle` includes selected files unchanged. The deterministic scripts under `scripts/` adapt additional upstream classes in the Gradle build directory. Edit those scripts or the loader adapters under `src/main/java`. Do not hand-edit generated files.

- The native Field Guide reads original book data without Patchouli. Some pages describe features pending implementation.
- All 15 data managers have source adapters. The JAR includes 933 definition files. Thirteen managers have client sync codecs. Some references remain optional until the rest of the content is registered.
- Implemented subsets include regional terrain, rocks and ores, panning, tools, knapping, pottery, quern, kiln, casting, heat, food, thirst, calendar and climate. Device logic and native screens are incomplete.
- Agriculture, animals, wood, machinery, progression, physics, rendering and integrations still need work. Use fresh worlds only. There is no save migration.

## Alpha 4.1 changes

Use this build in place of Alpha 4 for new worlds. It corrects the crash in terrain generation when the surface builder read an unassigned solid block. The surface, rock and air checks now handle Minecraft 26.4.1’s solid marker. This fixes the cause shown in the Alpha 4 crash report. World creation still needs in-game verification.

## Alpha 4 changes

LuxorFirmaCraft is now the default for new worlds. You can still choose a vanilla preset. A dedicated server with an explicit level-type keeps that choice.

The 125 regional biomes now drive terrain. The generator uses upstream height blending, river, shore and volcano sampling, aquifers, slope calculations, bedrock and layered rock. It looks for a spawn biome using the original seeded search. Repeated column queries share a worker-local sampling grid. Geology features are restricted to the LFC preset.

This build still uses vanilla grass blocks, dirt and fresh water. Full cave generation, special surfaces, salt water, flowing rivers, vegetation and animal populations are unfinished. The build has not been playtested. It does not include a confirmed fix for the intermittent Vulkan timeout seen on Alpha 3.

## Review

[Port plan](port-plan.csv) records 617 overlapping findings from 10 reviews, with source paths, dependencies and target APIs. P0 is the highest priority. A compiled bridge marks shared code that builds, with runtime behavior still unverified. Run `python3 scripts/inventory.py ..` for the baseline inventory.

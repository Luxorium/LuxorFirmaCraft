# LuxorFirmaCraft · Fabric 26.4.1

Alpha 3 is a local source port based on TerraFirmaCraft 1.21.x at bf5646cdc. It needs JDK 25, Python 3.10 or newer, Fabric Loader 0.20.1 and Fabric API 0.170.1+26.4.1. Run `./gradlew jar` from the Fabric directory. Build output is under `build/libs`. The original root build targets NeoForge.

## Source and data

The source of truth is the original `../src` tree. Keep the `tfc` namespace. Never install both mods together. `build.gradle` includes selected files unchanged. The deterministic scripts under `scripts/` adapt additional upstream classes in the Gradle build directory. Edit those scripts or the loader adapters under `src/main/java`. Do not hand-edit generated files.

- The local build contains a native Field Guide with the original book data. It has no Patchouli dependency. Some pages describe features pending implementation.
- All 15 data managers now have source adapters. The JAR includes 933 definition files. Thirteen managers have client sync codecs. Some references remain optional until the rest of the content is registered.
- Implemented subsets include regional sampling over vanilla terrain, rock and ore families, panning, tools, knapping, pottery, quern, kiln, casting, heat, food, thirst, calendar and climate. Device logic and native screens are incomplete.
- This snapshot lacks complete TFC terrain, agriculture, animal behavior, wood, machinery, crafting progression, physics, rendering and integrations. No upgrade support for existing worlds. Keep existing saves separate.

## Alpha 3 changes

Choose the LuxorFirmaCraft world type in a fresh world to try the regional biome source. The preset uses 125 original biome definitions, the original river overrides and a seeded resolver that samples each quart column once per chunk. Other presets keep their own biome sources. Vanilla heights and carvers are temporary. Terrain may disagree with biome names. The preset lacks TFC trees, vegetation, animal spawns and surface decoration.

The upstream biome, river, shore and volcano noise, biome blending and chunk height classes now compile. They are not yet connected to terrain placement. This build has not been launched.

## Alpha 2 changes

The region generator now runs the original karst, river and lake, and biome choice stages after rock selection. The build includes the 125 upstream biome identifiers in layer order, forest layers, river partitioning, and chunk climate and groundwater sampling. Per-worker caches and a shared read-only rock table reduce duplicate work.

In Alpha 2, Minecraft supplied terrain heights and visible biomes. That build does not yet place the full TFC river system or populate its forests. It is a development snapshot and has only been compiled and packaged. The original audit records the alpha 1 baseline.

## Review

[Port plan](port-plan.csv) records 617 overlapping findings from 10 reviews, with source paths, dependencies and target APIs. P0 is the highest priority. A compiled bridge marks shared code that builds, with runtime behavior still unverified. Run `python3 scripts/inventory.py ..` for the baseline inventory.

Next, connect the upstream height filler to chunk generation, port shared transactional item and fluid storage, and connect recipe serializers to device consumers. Keep the custom world preset separate from ordinary vanilla worlds. This alpha was assembled without current runtime tests.

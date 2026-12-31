# LuxorFirmaCraft · Fabric 26.4.1

The Fabric port is based on TerraFirmaCraft 1.21.x at ac809dfdb. It needs JDK 25, Python 3.10 or newer, Fabric Loader 0.20.1 and Fabric API 0.170.1+26.4.1. Run `./gradlew jar` from the Fabric directory. Build output is under `build/libs`. The original root build targets NeoForge.

## Source and data

The source of truth is the original `../src` tree. Keep the `tfc` namespace. Never install both mods together. `build.gradle` includes selected files unchanged. The deterministic scripts under `scripts/` adapt additional upstream classes in the Gradle build directory. Edit those scripts or the loader adapters under `src/main/java`. Do not hand-edit generated files.

- The native Field Guide reads original book data without Patchouli. Some pages describe features pending implementation.
- All 15 data managers have source adapters. The JAR includes 933 definition files. Thirteen managers have client sync codecs. Some references remain optional until the rest of the content is registered.
- Implemented subsets include regional terrain, rocks and ores, panning, tools, knapping, pottery, quern, kiln, casting, heat, food, thirst, calendar and climate. Device logic and native screens are incomplete.
- Agriculture, animals, wood, machinery, progression, physics, rendering and integrations still need work. Use fresh worlds only. There is no save migration.

## Alpha 5.1 changes

Use this build instead of Alpha 5. It fixes a startup crash by creating lumber stacks when the saw recipe is crafted, after Minecraft binds item components. It also fixes missing twig and lumber textures and converts loot conditions for tools, crop maturity and double plants to the 26.4.1 format. A local check reached the menu and spawned in a new LuxorFirmaCraft survival world using software OpenGL.

## Alpha 5 changes

Start a fresh LuxorFirmaCraft world to see the new forests, grasses and clay deposits. The generator uses upstream climate ranges, 56 tree configurations and 20 wood species. Six kinds of indicator plants can mark nearby clay. Look for wild crops and collect seeds. The 27 varieties mature from June through October on the local hemisphere’s calendar.

- Pick up twigs, cut grass with a knife for straw and use an axe to fell or strip logs. A saw turns wood into lumber.
- Drop three sticks and a fuel log together on solid ground. Hold the firestarter on the ground under them. Kindling improves the chance of ignition. Open the firepit to feed it, cook food or heat items. Bellows boost the heat.
- This build incorporates the upstream pit kiln changes through ac809dfdb. A loaded or burning kiln rejects extra logs. It also restores several dirt and rock sound effects.

Cultivation, full forest ecology and many device recipes are still in progress. Clay, dirt, grass blocks and fresh water use vanilla materials. The port still lacks major cave, river and animal systems. This alpha has no confirmed fix for the intermittent Vulkan timeout reported on Alpha 3.

## Release stages

- **Alpha** ports and connects the remaining upstream systems.
- **Beta** begins after gameplay coverage is complete. Focus on stability, multiplayer, performance, compatibility and fixes.
- **Release candidate** is planned after Beta. Check the exact proposed build with fresh and saved worlds, a dedicated server, and the supported rendering setup. Fix any blocking regressions and repeat those checks on the new candidate.
- **1.0.0** is reserved for a complete, stable Fabric 26.4.x port with documented compatibility, licensing and release artifacts. Only alphas publish automatically.

## Review

[Port plan](port-plan.csv) records 617 overlapping findings from 10 reviews, with source paths, dependencies and target APIs. P0 is the highest priority. A compiled bridge marks shared code that builds, with runtime behavior still unverified. Run `python3 scripts/inventory.py ..` for the baseline inventory.

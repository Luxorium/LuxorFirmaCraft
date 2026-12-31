# LuxorFirmaCraft

An independent Fabric port of [TerraFirmaCraft 1.21.x](https://github.com/TerraFirmaCraft/TerraFirmaCraft/tree/ac809dfdbd605512de50f1aa87aba7b023930a6e), modified by Luxorium on December 30–31, 2026.

**Experimental build for Minecraft 26.4.1.** Use a fresh test world. The port is incomplete and its save format can change. It keeps the `tfc` namespace. Never load both mods together or use this build to upgrade an existing world.

## Build and play

Use a JDK 25 and Python 3.10 or newer. Build from the Fabric directory.

```sh
cd fabric
./gradlew build
```

Install the JAR from `fabric/build/libs/` in a separate Minecraft 26.4.1 profile with Fabric Loader 0.20.1 and Fabric API 0.170.1+26.4.1. Use matching versions on the server. The native Field Guide reads the original book data without Patchouli. JEI is optional and shows TFC recipes. A few guide pages describe screens and integrations still awaiting their port.

Find loose rocks on the ground. Pick up two of the same kind, then use the stack in the air to knap a tool head. Combine the head with a stick. Try cutting grass with a knife for straw or shaping five clay balls into pottery.

## Development

The port lives in `fabric/`. The repository root retains the NeoForge 1.21.1 reference project, its data and generators. The Fabric build directly reuses selected original Java sources and converts assets and recipes with the Python scripts in `fabric/scripts/`. Minecraft keeps its own music in this build. See [port status](fabric/PORT.md) before testing.

Keep these notices, the license, a dated description of modifications and corresponding source with distributed builds. Check the separately licensed legacy material before release. Report problems with this port to its maintainer.

## Release plan

Find the JAR, source and SHA-256 checksums on [GitHub Releases](https://github.com/Luxorium/LuxorFirmaCraft/releases).

[Track all 617 tasks and release scores](fabric/PROGRESS.md). Alpha 7 completes the 156 partial items and Alpha 7.1 adds JEI support. Alpha 8 targets the remaining open items. Beta and a release candidate follow.

For each alpha, set a unique version in `fabric/build.gradle`, add `## Alpha N changes` to `fabric/PORT.md` and push to `fabric-26.4.x`. [GitHub Actions](.github/workflows/fabric-alpha.yml) builds the JAR, tags that commit and publishes a prerelease after verifying the uploads. Existing releases stay unchanged. To retry a failed release, rerun its original workflow run.

## License and third-party notices

Licensed under the [EUPL, Version 1.2](LICENSE.txt) unless otherwise noted.

- `FastNoiseLite.java` is licensed under the [MIT License](https://github.com/Auburn/FastNoiseLite/blob/72d212e005e62c886c06f55f740571116f361571/LICENSE) and is modified from [FastNoiseLite](https://github.com/Auburn/FastNoiseLite)
- `resources/bsc5p_radec_min.json` is a catalog and is used under the [CC-BY 4.0](https://creativecommons.org/licenses/by/4.0/deed.en) unmodified from [BSC5P-JSON-XYZ](https://github.com/frostoven/BSC5P-JSON-XYZ)

## Audio credits

- TerraFirmaCraft supplies the sound effects under [CC0](https://creativecommons.org/publicdomain/zero/1.0/) except where noted.
- TerraFirmaCraft adapted Benboncan’s [Rockfall in mine.wav](https://freesound.org/people/Benboncan/sounds/60085/) as `rock_slide_long_3`. Both use [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- Mike “Menoch” Pelaez composed TerraFirmaCraft’s original soundtrack. This Fabric build excludes the five recordings.

## Upstream acknowledgments

Based on original work by Robert "Bioxx" Anthony, Amanda "Kittychanley" Halek and others.

Parts of this project are edited source code from the original TerraFirmaCraft for 1.7.10 mod. They are used under a different license with permission from the original author (Bioxx).

Thanks to [AlcatrazEscapee](https://github.com/alcatrazEscapee) for invaluable contributions, project guidance and leadership from the Minecraft 1.12 era in 2018, all the way until 1.20 in 2025.

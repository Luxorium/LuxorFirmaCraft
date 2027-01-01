# LuxorFirmaCraft

An independent Fabric port of [TerraFirmaCraft 1.21.x](https://github.com/TerraFirmaCraft/TerraFirmaCraft/tree/897b733a49557e79d99cbbf6b262ed8112af3ba6), modified by Luxorium on December 30, 2026 through January 1, 2027.

**Experimental build for Minecraft 26.4.1.** Use a fresh test world. The save format can change between builds. It keeps the `tfc` namespace. Never load both mods together or use this build to upgrade an existing world.

## Build and play

Use a JDK 25 and Python 3.10 or newer. Build from the Fabric directory.

```sh
cd fabric
./gradlew build
```

Install the JAR from `fabric/build/libs/` in a separate Minecraft 26.4.1 profile with Fabric Loader 0.20.1 and Fabric API 0.170.1+26.4.1. Use matching versions on the server. The native Field Guide reads the original book data without Patchouli. Optional recipe viewers include JEI with Mezz Config and [EMI – Port Forward](https://modrinth.com/mod/pf-emi). Jade and The One Probe can show details about animals, crops and devices.

Find loose rocks on the ground. Pick up two of the same kind, then use the stack in the air to knap a tool head. Combine the head with a stick. Try cutting grass with a knife for straw or shaping five clay balls into pottery.

## Development

`fabric/` reuses original Java sources. Its Python scripts convert the 1.21.1 assets and recipes. The repository root retains the NeoForge reference project, data and generators.

Keep these notices, the license, a dated description of modifications and corresponding source with distributed builds. Check the separately licensed legacy material before release. Report problems with this port to its maintainer.

## Release plan

Find the JAR, source and SHA-256 checksums on [GitHub Releases](https://github.com/Luxorium/LuxorFirmaCraft/releases).

Alpha 8 completes the [617-item checklist](fabric/PROGRESS.md). See [port notes](fabric/PORT.md) for limitations and verification. Beta focuses on stability and compatibility.

Give each alpha a unique version in `fabric/build.gradle` and an `## Alpha N changes` section in `fabric/PORT.md`. Pushing to `fabric-26.4.x` triggers [GitHub Actions](.github/workflows/fabric-alpha.yml) to build, tag, verify and publish a prerelease. Retry failures by rerunning the original workflow.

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

# LuxorFirmaCraft

An independent Fabric port of [TerraFirmaCraft 1.21.x](https://github.com/TerraFirmaCraft/TerraFirmaCraft/tree/897b733a49557e79d99cbbf6b262ed8112af3ba6), modified by Luxorium on December 30, 2026 through January 2, 2027.

**[Download Beta 1](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-beta.1)** · [Multiplayer and saves](fabric/BETA1.md) · [Changelog](CHANGELOG.md) · [Alpha 9](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.9)

A survival mod in beta for Minecraft Java Edition 26.4.1. Start with loose rocks and sticks, fire pottery in a pit kiln, grow food through the seasons and work your way up to steel.

**Beta 1** starts the multiplayer and save compatibility phase. Start a new world once and back it up before each update. Our goal is to let you keep playing that world through the beta series. Save compatibility and exact parity with TerraFirmaCraft remain unverified.

## Play

1. Create a separate Minecraft 26.4.1 instance with Java 25 and Fabric Loader 0.20.1.
2. Install Fabric API 0.170.1+26.4.1 and the LuxorFirmaCraft JAR from the release. Use matching builds on the server. Do not put the source ZIP in the mods folder.
3. Use one TFC build at a time. This port keeps the original `tfc` namespace. The Field Guide works without Patchouli.
4. For singleplayer, create a fresh world. For a dedicated server, set `level-type=tfc:overworld` before first launch and join through Multiplayer. [Server setup and upgrade instructions](fabric/BETA1.md) cover both paths.

**Known item loss** · Empty shulker boxes before dyeing or bleaching them in a barrel. Beta 1 can lose their contents and names.

Pick up two loose rocks of the same kind. Use the stack in the air to knap a tool head, then craft it with a stick. Cut grass with a knife for straw. Shape pottery from five clay balls.

For recipes, use JEI with Mezz Config or [EMI – Port Forward](https://modrinth.com/mod/pf-emi). Jade and The One Probe can show details about animals, crops and devices. See the [optional performance and recipe mods](fabric/BETA1.md#optional-mods).

## Development

Build with JDK 25 and Python 3.10 or newer. From `fabric/`, run `./gradlew jar`. The separate `check` task runs the automated suites. Find the JAR in `fabric/build/libs/`. The NeoForge source at the root is the reference. The port reuses its Java, data and assets. See [port notes](fabric/PORT.md).

Alpha 8 closed all [617 implementation findings](fabric/PROGRESS.md). The [Alpha 9 work list](fabric/alpha-9.csv) separates changes from remaining verification. Beta updates focus on real play reports, stability and keeping existing saves. A release candidate precedes 1.0.

Report port problems to Luxorium. Include versions, reproduction steps and relevant log excerpts with personal information removed. Keep the license, credit, dated modification notes and corresponding source with distributions. Review separately licensed legacy material before release.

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

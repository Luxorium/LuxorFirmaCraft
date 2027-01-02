# LuxorFirmaCraft · Fabric 26.4.1

Based on TerraFirmaCraft 1.21.x at 897b733a4. Requires JDK 25, Python 3.10+ (3.11+ for the config importer), Fabric Loader 0.20.1 and Fabric API 0.170.1+26.4.1. Build with `./gradlew jar` in `fabric/`. The JAR goes in `build/libs/`.

## Source and data

Keep the `tfc` namespace. Never install both mods together. The build reuses selected code and data from `../src`. Edit the loader adapters in `src/main/java/` or the generators in `scripts/`. Generated files belong in the build directory.

- The native Field Guide reads original book data without Patchouli. Recipe figures, world previews and links use the loaded game data.
- All 15 data managers support reloads. The server synchronizes 13 with clients. `python3 scripts/validate_assets.py MINECRAFT_JAR` checks every model and texture reference after a build.
- Add-ons can use TFC's world generation types. Use the [Alpha 9 notes](ALPHA9.md) for pack conversion, event hooks and limits.
- Use fresh worlds. Import 1.21.1 saves only on disposable copies.

[Beta 1 downloads](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-beta.1) · [Dedicated servers and backups](BETA1.md) · [Alpha 9 work list](alpha-9.csv)

## Beta 1 changes

- Sealed barrels evaluate each recipe at completion, including while catching up after a chunk reload. Each tick can complete up to 32 steps.
- Blast furnaces check stored inputs and catalysts against the loaded recipes before heating. Invalid charges return their queued items above the furnace.

## Alpha 9 changes

- Restored missing survival interactions, stack limits, tool and fire behavior, drops, device loot and recipe priority. A shattered mold now returns the cast item safely.
- Updated generation, weather, calendar, livestock, multiplayer tracking, item models, rarity, translations, pack overrides and add-on events.
- Preserved earlier palette defaults on load. C2ME’s replacement serializer bypasses the chunk marker, so the mod declares that setting incompatible.
- See [playtest notes](ALPHA9.md) for configuration, media and verification limits.

## Alpha 8 changes

Alpha 8 finished the original 617 findings. See the [changelog](../CHANGELOG.md) and [test results](ALPHA8.md) for the historical scope.

## Known differences

- The soundtrack stays out until its composer permits it. Eight TFC disc recipes return vanilla discs. The five original recordings are excluded.
- Vanilla recipes added after 1.21.1 are off when they belong to a family TFC disables, such as copper tools.
- `enableForcedTFCGameRules` is on by default for new configurations. Existing values are preserved. Glow arrows are also tagged as arrows. Two advancements use corrected icons, because upstream's icons fail to load.
- The Fabric build uses the 26.4.1 EMI – Port Forward API. Other EMI forks and versions remain unverified.

## Release stages

Beta 1 is the first save baseline. Prioritize compatible fixes, multiplayer stability and performance. Document any migration and rollback requirements before release. Before 1.0.0, verify the release candidate on fresh and saved worlds, dedicated servers and supported graphics configurations. Give each alpha a unique version in `build.gradle` and an `## Alpha N changes` section here. A push to `fabric-26.4.x` starts the [publication workflow](../.github/workflows/fabric-alpha.yml). Only new alpha versions publish automatically. Publish betas manually as prereleases with a matching annotated tag, mod JAR, source ZIP and SHA-256 checksums.

## Verification

Use `./gradlew jar` to package the mod. Run `./gradlew check` separately for automated verification. The build adapts the portable upstream JUnit suites and runs server GameTests in an isolated directory under `build/run`. Test classes stay out of the mod JAR. Run `python3 progress.py` after recording review evidence in `milestones.csv`.

## Review

[Port plan](port-plan.csv) records 617 overlapping findings from ten reviews. P0 has highest priority. [Checklist](checklist.csv) records the implementation evidence. Run `python3 scripts/inventory.py ..` for the baseline inventory.

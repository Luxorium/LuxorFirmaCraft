# Alpha 8 test notes

[Download Alpha 8](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.8) · [Current Beta 1 setup](BETA1.md) · [Changes](../CHANGELOG.md) · [Alpha 9 work list](alpha-9.csv)

## What can I play?

Use a fresh Minecraft Java 26.4.1 world with Java 25, Fabric Loader 0.20.1 and Fabric API 0.170.1+26.4.1. Alpha 8 is a prerelease. Keep backups outside the instance. The mod and server need matching versions.

**Original TFC 1.21.1 worlds** can sometimes open in the experimental importer. Try only a disposable copy. Never open the only copy of a world or return the converted save to the old game.

Two test copies of one TFC 4.2.17 world opened, saved and reopened. The 169 previously complete chunks retained all 4,737,073 TFC blocks by ID and all 112 original entity identities survived. Some block properties, block entity and animal data changed. The tests do not establish that every machine, base, add-on, dimension or chunk border migrates safely. A plain vanilla world was outside this test.

## What still differs from TFC?

Alpha 8 implements all [617 reviewed findings](PROGRESS.md). The follow-up comparison used the pinned [TFC 1.21.x reference](https://github.com/TerraFirmaCraft/TerraFirmaCraft/tree/897b733a49557e79d99cbbf6b262ed8112af3ba6). All original block, item, entity type and fluid IDs loaded. These gameplay differences remain in Alpha 8.

- All 22 fresh jams failed to start eating. Players could eat 25 vanilla foods that original TFC rejects. Some crafted meals gained extra nutrition.
- Lit firepits, grills, pots and a hot charcoal forge failed to ignite nearby wood during controlled tests. Some plants dropped extra items and some tools mined at different speeds.
- Empty molds, dyed unfired vessels and boats took extra slots. Of 43,170 tested crafting grids, 39 failed across four recipes.
- Vanilla natural regeneration, phantoms, patrols and wandering traders remain enabled by default. Set `enableForcedTFCGameRules=true` in `config/tfc-survival.properties` before startup for TFC defaults, unless overridden by server settings.
- Custom deposits, container drops, recipe IDs and world generation overrides have compatibility gaps. The same seed can produce differences in vegetation and ore placement.
- The original music recordings and eight related recipe IDs are excluded.

## What was tested?

The January 1 build passed 132 unit tests, 16 server GameTests and 218 distinct game checks. Two local clients exercised joining, reconnects, reloads, dimension changes, death and respawn. Long-running dedicated servers and full survival progression need further testing.

The client tests included JEI 32.5.0.18 with Mezz Config, EMI – Port Forward 0.1.0+26.4.1, Jade 26.4.3 and The One Probe 26.4-17.0.1. JEI transfers also require JEI on the server. The graphics trial used Intel Vulkan at reduced distances. Distant Horizons still warns about the custom generator.

## Verify a download

[Build run](https://github.com/Luxorium/LuxorFirmaCraft/actions/runs/53190843350) · [Source](https://github.com/Luxorium/LuxorFirmaCraft/tree/1c2cc559f8119a7fe64b8f08227aa0c9ae457ddd)

Download the named JAR, the matching LuxorFirmaCraft source ZIP and SHA256SUMS.txt from the same release. Run `sha256sum -c SHA256SUMS.txt` in their directory. The Alpha 8 JAR SHA-256 is `50ceb3d91111861b8522347417179249bd90722ea1c29619d5c21316e672240d`.

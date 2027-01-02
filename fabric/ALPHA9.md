# Alpha 9 · January 2, 2027

[Download Alpha 9](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.9) · [Beta 1](BETA1.md) · [Changes](../CHANGELOG.md)

Use Java 25, Minecraft 26.4.1, Fabric Loader 0.20.1 and Fabric API 0.170.1+26.4.1. Install only one mod with the ID `tfc`. Use a fresh world. Keep original saves separate.

**Keep filled or named shulker boxes out of barrel dye and bleach recipes.** These recipes can discard the contents and custom name. Empty the box first.

## Gameplay changes

- Heating a stack in a small vessel now gives each potential output its own chance to succeed. Bloomeries start each pickup pass with the catalyst.
- Crucibles pour above the melting point and keep fractional temperatures. A blocked output leaves shift-clicked molds in your inventory. Disabling automation safely ends a connected casting channel.
- Molten metal cools through skipped nights. Lamp fuel, compost, hot glass and manatee algae use elapsed player time. Jade uses the same timers for its estimates.
- Blowpipes play tool sounds during use. A valid step can finish as the glass cools. Full operation histories stop taking powder. Removing a pouring table also removes the unsupported hot glass.
- Eat jams, pan custom deposits, log trees, kindle fires from hot devices and recover tools even when their molds break. Metal grates preserve spring water. Twigs and fallen leaves now share ground cover behavior.
- The port uses the original recipe priorities, item rarity, food and mining rules, animal diets and tracking settings. Weather, sleep, hunger and growth use the TFC calendar.
- Eight restored crafting recipes use vanilla discs. The five original soundtrack recordings remain excluded. The VR firestarter uses the Vivecraft API when available. Actual headset behavior is unverified.

## Optional performance pack

Alpha 9 used [Remarkably Optimized 1.15.77](https://modrinth.com/modpack/remarkably/version/r3DkanCi) for Fabric 26.4.1. Keep one copy of Fabric API and replace the pack’s 0.170.0 with 0.170.1. Jade 26.4.3, JEI, Mezz Config and Distant Horizons are additions. These mods are separate downloads.

Keep C2ME’s `ioSystem.gcFreeChunkSerializer` off. It bypasses the writer that marks the palette version for saved chunks. The Fabric metadata declares this conflict so other C2ME optimizations can stay enabled.

## Config and add-ons

New configs enforce TFC rules for health regeneration, patrols, phantoms and wandering traders. Existing explicit values remain in effect. Both ignition probabilities default to 0.25. The port separates the firestarter and flint settings, ingot and fire ingot capacities, and scythe and bell capacities.

From `fabric/`, use new destination folders. The Python 3.11 config converter copies shared original values into the separate settings. The pack converter handles features, carvers, density functions and their tags. Convert other files separately.

```sh
python3 scripts/convert_config.py old-config new-config
python3 scripts/world_entries.py unpacked-pack new-worldgen-pack
```

[Fabric events](src/main/java/net/dries007/tfc/fabric/TFCEvents.java) expose fire starting and dousing, logging, prospecting, animal products and nutrition. Register callbacks during initialization. Fire dispatch stops at the first handled or denied action. Logging can veto tree felling. The prospect callback runs on both sides.

## Evidence and limits

Earlier development builds matched 43,170 crafting grids, 98,560 climate samples and all 115 advancement completions. Fresh scripted survival reached bronze in both games. Two clients recovered all 171 copper items through concurrent transfers, disconnect and restart. Repeated terrain comparisons found no consistent ID differences across 10,616,832 sampled positions. Individual generations still varied in both games.

The [32-item work list](alpha-9.csv) separates source changes from earlier measurements. Both advancement tabs now use 26.4.1 texture IDs. The latest heating, casting, clock and glassworking changes compiled with Java 25. They have not been playtested. Late-game survival, long sessions, save conversion, graphics compatibility and full parity remain unverified.

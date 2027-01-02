# LuxorFirmaCraft for Fabric

## [Beta 1](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-beta.1) · January 2, 2027

[Install or host a world](fabric/BETA1.md) · [Save and update guidance](fabric/BETA1.md#keep-playing-after-an-update)

- Sealed barrels now check food freshness when each treatment finished. Returning to an unloaded barrel can complete several treatments in order. A limit of 32 steps per tick protects against cyclic recipes.
- Blast furnaces recheck saved ore and catalyst pairs before heating on load or after a data pack reload. When a recipe no longer applies, the furnace returns the queued items and unspent fuel above the block.
- Beta 1 begins the multiplayer compatibility phase. Start fresh once and keep a complete backup before each update. A dedicated server started with this build. Long-term play and future save upgrades remain unverified.

## [Alpha 9](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.9) · January 2, 2027

[Release notes](fabric/ALPHA9.md) · [Full work list](fabric/alpha-9.csv)

- Small vessels now roll heating results per item. Shift-clicking a mold with the output occupied leaves it in your inventory. Casting channels stop safely when crucible automation is off.
- Molds, vessels, lamps, compost and hot glass now track elapsed player time. Restored blowpipe sounds and the support requirement for glass on pouring tables.
- Restored the mossy diorite and fluvisol mud backgrounds on the Story and World advancement tabs.
- Fixed a case where breaking a mold could lose the finished tool head. Restored fired mold stacking, jam and drink behavior, crafting remainders and ingredient checks.
- Updated tool speed, mining drops, logging, fire from hot devices, animal diets, piston reactions, light, fluid storage and ground cover.
- Restored deposit-driven pans, eight disc recipes, custom loot and world generation overrides. Original soundtrack recordings remain excluded.
- Aligned weather, time, default game rules, food exhaustion and animal aging. Updated item rarity, translations and client animations.
- Added six Fabric event hooks, config conversion and migration for earlier Fabric block states. Protected chunk markers when using C2ME.

## [Alpha 8](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-alpha.8) · January 1, 2027

Minecraft 26.4.1 · [Setup](README.md) · [Tests and known issues](fabric/ALPHA8.md)

- World creation now offers TFC generation settings. Climate, calendar, nutrition and HUD controls use the server settings.
- The native Field Guide shows recipe diagrams. The anvil has a plan picker, block placement has previews and casting channels show flowing metal.
- Revised survival, weather, animals, crops and combat. Recipes can inspect item components. Device capacities honor the server configuration.
- Improved synchronization across reload, travel, death and reconnects. The experimental importer can read old calendars and food. Test copies only.
- Added EMI – Port Forward integration and improved JEI transfers and Jade details.

Alpha 8 completed the original implementation checklist. [Alpha 9](fabric/alpha-9.csv) addresses differences found in direct tests against the original game. The five original recordings remain excluded.

See [earlier Fabric releases](https://github.com/Luxorium/LuxorFirmaCraft/releases) for older changes.

## Original TerraFirmaCraft 1.21.x changelog

The following entries belong to the upstream reference.

### Changes

- A new Christmas easter egg! Start exploring!
- Massively improved chunk generation performance in wet biomes
- Blast furnaces can no longer be melted down
- Added sewing recipe for flow banner pattern
- Added stripped logs to common tag for stipped logs (#3648)

### Fixes

- Fixed scythes duping double-tall plants in some situations
- Fixed incorrect lang keys for cheese and music disc barrel recipes (#3799)
- Fixed inconsistent block rotations when placing barrel racks (#3797)
- Remove broken fire spreading behavior of molten blocks in bloomery (#3790)
- Charcoal piles now drop the correct amount of charcoal when broken by non-player sources
- Bloom blocks now drop their contents when broken by non-player sources
- Fixed bloomeries destroying blooms when new ingredients are inserted (#3791)
- Fixed barrels inconsistently preventing fluid transfers (#3801)
- Fixed forging bonus damage multipliers being applied incorrectly for projectiles (#3800)
- Corrected berry bush lifecycles in field guide (#3798)
- Prevent crash when emptuing a bucket with a fluid without a flowing fluid registered (#3792)

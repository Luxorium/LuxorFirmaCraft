# Beta 1 · Multiplayer and saves

[Download Beta 1](https://github.com/Luxorium/LuxorFirmaCraft/releases/tag/v0.1.0-beta.1) · [Changelog](../CHANGELOG.md) · [Port notes](PORT.md)

Use **Minecraft Java 26.4.1**, **Java 25**, **Fabric Loader 0.20.1** and **Fabric API 0.170.1+26.4.1** on every computer. Put the API and `LuxorFirmaCraft-Fabric-26.4.1-0.1.0-beta.1.jar` in `mods/`. Keep one copy of each. Remove other builds with the ID `tfc` from this instance. The source ZIP and checksums belong outside `mods/`.

**Keep filled or named shulker boxes out of barrel dye and bleach recipes.** These recipes can discard the contents and custom name. Empty the box first.

## Start a world

For singleplayer, use a separate instance and create a fresh TFC world. For multiplayer, one dedicated server owns the world. Everyone joins through Multiplayer with the same build. Players do not need their own copy of the save.

1. Install the [Fabric server](https://fabricmc.net/use/server/) in an empty directory. Add Fabric API and the mod to its `mods/` directory.
2. Set these properties **before generating terrain**. Keep authentication on. For private play, enable the whitelist and add each account with `whitelist add PlayerName` in the server console.

```properties
level-name=world
level-type=tfc:overworld
gamemode=survival
online-mode=true
white-list=true
server-port=25565
```

3. Review the [Minecraft EULA](https://aka.ms/MinecraftEULA). Follow the Fabric launcher instructions to start the server. Wait for `Done`, then use the host name or LAN address in Multiplayer. Port 25565 is the default.

## Optional mods

The first multiplayer setup uses [Remarkably Optimized 1.15.77](https://modrinth.com/modpack/remarkably/version/r3DkanCi) with Fabric API updated to 0.170.1. Add Distant Horizons 3.5.0, Jade 26.4.3, JEI 32.5.0.18 and Mezz Config 0.7.6 separately. Install JEI and Mezz Config on the server for recipe transfers. The server uses C2ME, Lithium, FerriteCore, ModernFix and Quick Pack. Keep rendering, shader and UI mods on the clients.

On clients, [Xaero’s Minimap 26.6.8](https://modrinth.com/mod/xaeros-minimap/version/FIBAGeKL) and [World Map 1.47.10](https://modrinth.com/mod/xaeros-world-map/version/rIENEbvR) can run together. Both the world map and chisel mode default to **M**. Rebind one in Controls.

In `config/c2me.toml`, set `gcFreeChunkSerializer = false` in the existing `[ioSystem]` section on both sides. Its replacement writer skips the TFC chunk version marker.

Distant Horizons warns about the custom terrain generator. If distant generation fails, back up the server and set `chunkGeneratorMode = "PRE_EXISTING_ONLY"` under `[common.worldGenerator]` in `config/DistantHorizons.toml`. Restart the server to limit distant terrain to existing chunks.

## Keep playing after an update

- Stop the server cleanly. Copy the entire `world/` folder, configuration, server properties, whitelist and matching mod versions to a separate backup. For singleplayer, close the game and back up the instance.
- Read the next release notes. Update the server and clients together. Keep the existing world directory and level name. Never open an upgraded save with an older build. Restore its matching backup and software together if you need to roll back.
- Beta 1 is the baseline for future fixes. We aim to preserve these saves. Migration from 1.21.1 and earlier alphas remains experimental. Never try an import on your only copy.

## What has been verified

Two clients joined a fresh dedicated TFC world, then rejoined with both Xaero mods. Automated gameplay checks were paused for this release. Two-player progression, long sessions, graphics compatibility, exact terrain parity and long-term upgrades remain unverified. Earlier measurements belong to [Alpha 9 development](ALPHA9.md).

Report issues to Luxorium with the build, mods, steps, expected behavior and relevant log lines. Remove account details and private addresses first.

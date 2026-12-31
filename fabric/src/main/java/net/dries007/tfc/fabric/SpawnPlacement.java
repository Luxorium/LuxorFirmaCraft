/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.PlayerSpawnFinder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.LevelLoadListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.ServerLevelData;

/** Initial world-spawn selection, adapted from TFC's CreateSpawnPosition handler. */
public final class SpawnPlacement
{
    public static boolean setInitialSpawn(ServerLevel level, ServerLevelData data, boolean bonusChest,
        boolean debugWorld, LevelLoadListener listener)
    {
        if (debugWorld || !(level.getChunkSource().getGenerator() instanceof TFCChunkGenerator generator)) return false;
        final ChunkPos origin = generator.spawnOrigin(level.getSeed());
        final var stage = LevelLoadListener.Stage.PREPARE_GLOBAL_SPAWN;
        listener.start(stage, 0);
        listener.updateFocus(level.dimension(), origin);
        try
        {
            final BlockPos fallback = origin.getWorldPosition().offset(8, generator.getSpawnHeight(level), 8);
            data.setSpawn(LevelData.RespawnData.of(level.dimension(), fallback, 0f, 0f));
            int x = 0, z = 0, xStep = 0, zStep = -1;
            for (int tries = 0; tries < 1024; tries++)
            {
                if (x > -16 && x <= 16 && z > -16 && z <= 16)
                {
                    final BlockPos pos = PlayerSpawnFinder.getSpawnPosInChunk(level, new ChunkPos(origin.x() + x, origin.z() + z));
                    if (pos != null)
                    {
                        data.setSpawn(LevelData.RespawnData.of(level.dimension(), pos, 0f, 0f));
                        return true;
                    }
                }
                if (x == z || (x < 0 && x == -z) || (x > 0 && x == 1 - z))
                {
                    final int swap = xStep;
                    xStep = -zStep;
                    zStep = swap;
                }
                x += xStep;
                z += zStep;
            }
            LFC.LOGGER.warn("Unable to find a suitable spawn location; using the biome-center fallback");
            return true;
        }
        finally
        {
            if (bonusChest) LFC.LOGGER.warn("TFC does not place a bonus chest at world spawn");
            listener.finish(stage);
        }
    }

    private SpawnPlacement() {}
}

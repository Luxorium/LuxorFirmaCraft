/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;

import net.dries007.tfc.fabric.world.chunkdata.ForestType;
import net.dries007.tfc.fabric.world.chunkdata.LerpFloatLayer;
import net.dries007.tfc.fabric.world.chunkdata.RegionEnvironment;

/** Climate layers saved by NeoForge TFC, already adjusted for the generated terrain. */
record LegacyClimate(LerpFloatLayer rainfall, LerpFloatLayer rainfallVariance, LerpFloatLayer baseGroundwater,
    LerpFloatLayer temperature, ForestType forestType)
{
    private static final Map<ChunkAccess, Optional<LegacyClimate>> CACHE = new WeakHashMap<>();

    static LegacyClimate loaded(WorldGenLevel level, int x, int z)
    {
        if (!(level.getLevel() instanceof ServerLevel server)) return null;
        // getChunkNow is non-blocking, never requests a chunk, and returns null off the server thread.
        final ChunkAccess chunk = server.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return null;
        synchronized (CACHE)
        {
            return CACHE.computeIfAbsent(chunk, key -> LegacyChunkData.get(key).map(LegacyClimate::decode).flatMap(value -> value)).orElse(null);
        }
    }

    static Optional<LegacyClimate> decode(CompoundTag data)
    {
        final int status = data.getByte("status").orElseThrow(() -> new IllegalStateException("Legacy chunk climate has no status"));
        if (status == 0) return Optional.empty();
        if (status != 2 && status != 3) throw new IllegalStateException("Invalid legacy chunk climate status: " + status);
        final int forest = data.getByte("forestType").orElseThrow(() -> new IllegalStateException("Legacy chunk climate has no forest type"));
        final ForestType[] types = ForestType.values();
        if (forest < 0 || forest >= types.length) throw new IllegalStateException("Invalid legacy forest type: " + forest);
        return Optional.of(new LegacyClimate(layer(data, "rainfall"), layer(data, "rainVariance"), layer(data, "baseGroundwater"),
            layer(data, "temperature"), types[forest]));
    }

    private static LerpFloatLayer layer(CompoundTag data, String name)
    {
        final CompoundTag values = data.getCompound(name).orElseThrow(() -> new IllegalStateException("Legacy chunk climate missing " + name));
        return new LerpFloatLayer(value(values, name, "00"), value(values, name, "01"), value(values, name, "10"), value(values, name, "11"));
    }

    private static float value(CompoundTag values, String layer, String corner)
    {
        final float result = values.getFloat(corner).orElseThrow(() -> new IllegalStateException("Legacy chunk climate missing " + layer + "." + corner));
        if (!Float.isFinite(result)) throw new IllegalStateException("Invalid legacy chunk climate " + layer + "." + corner);
        return result;
    }

    Geology.Climate climate(int x, int z, float divergence)
    {
        final float u = (x & 15) / 16f, v = (z & 15) / 16f;
        return new Geology.Climate(temperature.getValue(u, v), rainfall.getValue(u, v), rainfallVariance.getValue(u, v), divergence);
    }

    float groundwater(int x, int z)
    {
        final float u = (x & 15) / 16f, v = (z & 15) / 16f;
        return Math.min(500f, rainfall.getValue(u, v) + baseGroundwater.getValue(u, v));
    }

    RegionEnvironment environment(RegionEnvironment fallback)
    {
        return new RegionEnvironment(rainfall, rainfallVariance, baseGroundwater, temperature, forestType, fallback.divergence());
    }
}

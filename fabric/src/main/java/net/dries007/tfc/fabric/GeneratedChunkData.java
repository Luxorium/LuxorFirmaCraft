/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.Optional;
import java.util.OptionalInt;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import net.dries007.tfc.fabric.world.biome.BiomeNoise;
import net.dries007.tfc.fabric.world.chunkdata.LerpFloatLayer;
import net.dries007.tfc.fabric.world.chunkdata.RegionEnvironment;
import net.dries007.tfc.fabric.world.chunkdata.ForestType;

/** Persistent generated-chunk data, separate from imported NeoForge attachments. */
public final class GeneratedChunkData
{
    private static final byte PARTIAL = 2, FULL = 3;

    private static final class Attachments
    {
        private static final AttachmentType<CompoundTag> DATA = AttachmentRegistry.<CompoundTag>create(LFC.id("generated_chunk_data"), builder ->
            builder.persistent(CompoundTag.CODEC).syncWith(ByteBufCodecs.COMPOUND_TAG, (target, player) -> {
                // A ProtoChunk-to-LevelChunk transfer calls setAttached during the LevelChunk
                // constructor, before the client has received its chunk. Suppress that early
                // update; Fabric sends the initial attachment after the chunk packet.
                if (!(target instanceof LevelChunk chunk)) return false;
                final var pos = chunk.getPos();
                return player.level().getChunkSource().getChunkNow(pos.x(), pos.z()) == chunk;
            }));
        private static final AttachmentType<CompoundTag> PENDING = AttachmentRegistry.create(LFC.id("structure_chunk_climate"));
    }

    public static void register()
    {
        Attachments.DATA.identifier();
        Attachments.PENDING.identifier();
    }

    public static Optional<CompoundTag> get(ChunkAccess chunk)
    {
        return Optional.ofNullable(actual(chunk).getAttached(Attachments.DATA)).map(CompoundTag::copy);
    }

    public record ClimateData(LerpFloatLayer rainfall, LerpFloatLayer rainfallVariance, LerpFloatLayer baseGroundwater,
        LerpFloatLayer temperature, ForestType forestType)
    {
        public float groundwater(int x, int z)
        {
            final float u = (x & 15) / 16f, v = (z & 15) / 16f;
            return Math.min(500f, rainfall.getValue(u, v) + baseGroundwater.getValue(u, v));
        }
    }

    /** Returns saved climate for either an imported or generated chunk, without loading another chunk. */
    public static Optional<ClimateData> climate(ChunkAccess chunk)
    {
        return payload(chunk).flatMap(LegacyClimate::decode).map(c ->
            new ClimateData(c.rainfall(), c.rainfallVariance(), c.baseGroundwater(), c.temperature(), c.forestType()));
    }

    /** The shallow climate payload sent only for fully generated chunks. */
    static Optional<CompoundTag> watcherClimate(ChunkAccess chunk)
    {
        return payload(chunk).flatMap(GeneratedChunkData::watcherPayload);
    }

    static Optional<CompoundTag> watcherPayload(CompoundTag data)
    {
        if (data.getByteOr("status", (byte) 0) != FULL) return Optional.empty();
        return LegacyClimate.decode(data).map(climate -> {
                final CompoundTag tag = new CompoundTag();
                tag.putByte("status", FULL);
                tag.putByte("forestType", (byte) climate.forestType().ordinal());
                tag.put("rainfall", climate.rainfall().write());
                tag.put("rainVariance", climate.rainfallVariance().write());
                tag.put("baseGroundwater", climate.baseGroundwater().write());
                tag.put("temperature", climate.temperature().write());
                return tag;
            });
    }

    /** Returns the saved pre-carving terrain height used for geological layers. */
    public static OptionalInt surfaceHeight(ChunkAccess chunk, int x, int z)
    {
        final Optional<CompoundTag> data = payload(chunk);
        if (data.isEmpty() || data.get().getByteOr("status", (byte) 0) != FULL) return OptionalInt.empty();
        final int[] heights = data.get().getIntArray("surfaceHeight").orElse(null);
        return heights == null || heights.length != 256 ? OptionalInt.empty() : OptionalInt.of(heights[(x & 15) + 16 * (z & 15)]);
    }

    public static Optional<int[]> aquiferSurfaceHeights(ChunkAccess chunk)
    {
        return payload(chunk).filter(data -> data.getByteOr("status", (byte) 0) == FULL)
            .flatMap(data -> data.getIntArray("aquiferSurfaceHeight"))
            .filter(heights -> heights.length == 16).map(int[]::clone);
    }

    static RegionEnvironment complete(ChunkAccess incoming, RegionEnvironment environment, int[] surface, int[] aquifer)
    {
        final ChunkAccess chunk = actual(incoming);
        final CompoundTag pending = chunk.removeAttached(Attachments.PENDING);
        final Optional<CompoundTag> legacy = LegacyChunkData.get(chunk);
        if (legacy.isPresent()) return LegacyClimate.decode(legacy.get()).map(climate -> climate.environment(environment)).orElse(environment);
        final CompoundTag existing = chunk.getAttached(Attachments.DATA);
        if (existing != null && existing.getByteOr("status", (byte) 0) == FULL)
            return decode(existing, environment).orElse(environment);
        final CompoundTag data = full(existing != null ? existing : pending != null ? pending : partial(environment), surface, aquifer);
        chunk.setAttached(Attachments.DATA, data);
        chunk.markUnsaved();
        if (chunk instanceof LevelChunk full && full.getLevel() instanceof ServerLevel server)
        {
            // Generation may finish on a worker. Only publish to current watchers on the server thread.
            server.getServer().execute(() -> {
                final var pos = full.getPos();
                if (server.getChunkSource().getChunkNow(pos.x(), pos.z()) == full)
                    WeatherClientClimate.refreshChunk(server, full);
            });
        }
        return decode(data, environment).orElseThrow();
    }

    static void prepareStructureClimate(ChunkAccess incoming, RegionEnvironment environment)
    {
        final ChunkAccess chunk = actual(incoming);
        if (LegacyChunkData.get(chunk).isEmpty() && chunk.getAttached(Attachments.DATA) == null
            && chunk.getAttached(Attachments.PENDING) == null)
            chunk.setAttached(Attachments.PENDING, partial(environment));
    }

    static CompoundTag full(CompoundTag partial, int[] surface, int[] aquifer)
    {
        if (surface.length != 256 || aquifer.length != 16) throw new IllegalArgumentException("Invalid TFC chunk height arrays");
        final LerpFloatLayer base = LegacyClimate.decode(partial).orElseThrow().baseGroundwater();
        final CompoundTag data = partial.copy();
        final LerpFloatLayer adjusted = new LerpFloatLayer(
            adjust(base.value00(), surface[0]), adjust(base.value01(), surface[240]),
            adjust(base.value10(), surface[15]), adjust(base.value11(), surface[255]));
        data.put("baseGroundwater", adjusted.write());
        data.putIntArray("surfaceHeight", surface.clone());
        data.putIntArray("aquiferSurfaceHeight", aquifer.clone());
        data.putByte("status", FULL);
        return data;
    }

    static Optional<RegionEnvironment> environment(ChunkAccess chunk, RegionEnvironment fallback)
    {
        chunk = actual(chunk);
        final Optional<CompoundTag> legacy = LegacyChunkData.get(chunk);
        if (legacy.isPresent()) return LegacyClimate.decode(legacy.get()).map(climate -> climate.environment(fallback));
        final CompoundTag persistent = chunk.getAttached(Attachments.DATA);
        final CompoundTag data = persistent != null ? persistent : chunk.getAttached(Attachments.PENDING);
        return data == null ? Optional.empty() : decode(data, fallback);
    }

    static Optional<RegionEnvironment> loaded(WorldGenLevel level, int x, int z, RegionEnvironment fallback)
    {
        final ChunkAccess chunk;
        if (level instanceof WorldGenRegion region)
        {
            if (!region.hasChunk(x >> 4, z >> 4)) return Optional.empty();
            chunk = region.getChunk(x >> 4, z >> 4, ChunkStatus.EMPTY, false);
        }
        else if (level.getLevel() instanceof ServerLevel server)
            chunk = server.getChunkSource().getChunkNow(x >> 4, z >> 4);
        else return Optional.empty();
        return chunk == null ? Optional.empty() : environment(chunk, fallback);
    }

    private static Optional<RegionEnvironment> decode(CompoundTag data, RegionEnvironment fallback)
    {
        return LegacyClimate.decode(data).map(climate -> climate.environment(fallback));
    }

    static CompoundTag partial(RegionEnvironment environment)
    {
        final CompoundTag data = new CompoundTag();
        data.putByte("status", PARTIAL);
        data.put("rainfall", environment.rainfall().write());
        data.put("rainVariance", environment.rainfallVariance().write());
        data.put("baseGroundwater", environment.baseGroundwater().write());
        data.put("temperature", environment.temperature().write());
        data.putByte("forestType", (byte) environment.forestType().ordinal());
        data.putLong("lastRandomTick", Integer.MIN_VALUE);
        data.putByte("nextSnowPosition", (byte) 0);
        return data;
    }

    private static float adjust(float base, int height)
    {
        return base * Mth.clampedMap(height, BiomeNoise.SEA_LEVEL_Y + 10, BiomeNoise.SEA_LEVEL_Y + 25, 1f, 0f);
    }

    private static ChunkAccess actual(ChunkAccess chunk)
    {
        return chunk instanceof ImposterProtoChunk impostor ? impostor.getWrapped() : chunk;
    }

    private static Optional<CompoundTag> payload(ChunkAccess incoming)
    {
        final ChunkAccess chunk = actual(incoming);
        final Optional<CompoundTag> legacy = LegacyChunkData.get(chunk);
        if (legacy.isPresent()) return legacy;
        final CompoundTag persistent = chunk.getAttached(Attachments.DATA);
        return Optional.ofNullable(persistent != null ? persistent : chunk.getAttached(Attachments.PENDING));
    }

    private GeneratedChunkData() {}
}

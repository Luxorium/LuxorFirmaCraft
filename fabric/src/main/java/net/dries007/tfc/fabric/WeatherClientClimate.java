/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;

/** Climate data for local precipitation, including chunks imported from NeoForge saves. */
public final class WeatherClientClimate
{
    public record Model(boolean managed, boolean enabled, long segmentId, int left, int length, float intensity,
                        int nextLeft, int nextLength, float nextIntensity, long day, float dailyNoise, float nextDailyNoise, float temperatureScale, float fog, float nextFog)
    {
        static final StreamCodec<io.netty.buffer.ByteBuf, Model> CODEC = new StreamCodec<>() {
            public Model decode(io.netty.buffer.ByteBuf buf) {
                return new Model(ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), buf.readFloat(),
                    ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), buf.readFloat(),
                    ByteBufCodecs.VAR_LONG.decode(buf), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
            }
            public void encode(io.netty.buffer.ByteBuf buf, Model m) {
                ByteBufCodecs.BOOL.encode(buf, m.managed()); ByteBufCodecs.BOOL.encode(buf, m.enabled());
                ByteBufCodecs.VAR_LONG.encode(buf, m.segmentId()); ByteBufCodecs.VAR_INT.encode(buf, m.left());
                ByteBufCodecs.VAR_INT.encode(buf, m.length()); buf.writeFloat(m.intensity());
                ByteBufCodecs.VAR_INT.encode(buf, m.nextLeft()); ByteBufCodecs.VAR_INT.encode(buf, m.nextLength());
                buf.writeFloat(m.nextIntensity()); ByteBufCodecs.VAR_LONG.encode(buf, m.day());
                buf.writeFloat(m.dailyNoise()); buf.writeFloat(m.nextDailyNoise()); buf.writeFloat(m.temperatureScale()); buf.writeFloat(m.fog()); buf.writeFloat(m.nextFog());
            }
        };
    }
    private record StampedModel(net.minecraft.resources.Identifier dimension, Model value)
    {
        static final StreamCodec<io.netty.buffer.ByteBuf, StampedModel> CODEC = StreamCodec.composite(
            net.minecraft.resources.Identifier.STREAM_CODEC, StampedModel::dimension, Model.CODEC, StampedModel::value, StampedModel::new);
    }
    private static final AttachmentType<StampedModel> MODEL = AttachmentRegistry.create(LFC.id("weather_client_model"),
        builder -> builder.syncWith(StampedModel.CODEC, AttachmentSyncPredicate.targetOnly()));
    private static final AttachmentType<CompoundTag> CLIMATE = AttachmentRegistry.create(LFC.id("weather_client_climate"),
        builder -> builder.syncWith(ByteBufCodecs.COMPOUND_TAG, (target, player) -> {
            if (!(target instanceof LevelChunk chunk)) return false;
            var pos = chunk.getPos();
            return player.level().getChunkSource().getChunkNow(pos.x(), pos.z()) == chunk;
        }));

    /** Wind where the player stands, in 1/256 steps so that it is only sent when it changes. */
    private record Wind(int x, int z)
    {
        static final StreamCodec<io.netty.buffer.ByteBuf, Wind> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Wind::x, ByteBufCodecs.VAR_INT, Wind::z, Wind::new);
    }
    private record StampedWind(net.minecraft.resources.Identifier dimension, Wind value)
    {
        static final StreamCodec<io.netty.buffer.ByteBuf, StampedWind> CODEC = StreamCodec.composite(
            net.minecraft.resources.Identifier.STREAM_CODEC, StampedWind::dimension, Wind.CODEC, StampedWind::value, StampedWind::new);
    }
    private static final AttachmentType<StampedWind> WIND = AttachmentRegistry.create(LFC.id("weather_client_wind"),
        builder -> builder.syncWith(StampedWind.CODEC, AttachmentSyncPredicate.targetOnly()));

    static net.minecraft.world.phys.Vec2 wind(Player player)
    {
        final StampedWind stamp = ((AttachmentTarget) player).getAttached(WIND);
        if (stamp == null || !stamp.dimension().equals(player.level().dimension().identifier())) return net.minecraft.world.phys.Vec2.ZERO;
        final Wind wind = stamp.value();
        return new net.minecraft.world.phys.Vec2(wind.x() / 256f, wind.z() / 256f);
    }

    private static final class ReadCache
    {
        java.lang.ref.WeakReference<ChunkAccess> chunk = new java.lang.ref.WeakReference<>(null);
        CompoundTag source;
        LegacyClimate value;
    }
    private static final ThreadLocal<ReadCache> READ_CACHE = ThreadLocal.withInitial(ReadCache::new);
    private static final java.util.Set<ChunkAccess> WATCHED = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    static Model model(Player player)
    {
        final StampedModel stamp = ((AttachmentTarget) player).getAttached(MODEL);
        return stamp != null && stamp.dimension().equals(player.level().dimension().identifier()) ? stamp.value() : null;
    }
    static void clearClientCache() { READ_CACHE.remove(); }

    static void invalidateClientChunk(ChunkAccess chunk)
    {
        if (READ_CACHE.get().chunk.get() == chunk) READ_CACHE.remove();
    }

    static void watchClientChunk(ChunkAccess chunk)
    {
        invalidateClientChunk(chunk);
        synchronized (WATCHED)
        {
            if (WATCHED.add(chunk)) chunk.onAttachedSet(CLIMATE).register((previous, next) -> invalidateClientChunk(chunk));
        }
    }

    /** The already-synchronized chunk climate; never requests or loads chunks. */
    static LegacyClimate localClimate(ChunkAccess chunk)
    {
        if (chunk == null) return null;
        final CompoundTag source = chunk.getAttached(CLIMATE);
        final ReadCache cache = READ_CACHE.get();
        if (cache.chunk.get() != chunk || cache.source != source)
        {
            cache.chunk = new java.lang.ref.WeakReference<>(chunk);
            cache.source = source;
            cache.value = source == null ? null : LegacyClimate.decode(source).orElse(null);
        }
        return cache.value;
    }

    public static void register()
    {
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, newlyGenerated) -> refreshChunk(level, chunk));
    }

    /** Fabric sends this attachment after each chunk packet and to current watchers on changes. */
    static void refreshChunk(net.minecraft.server.level.ServerLevel level, LevelChunk chunk)
    {
        if (!SurvivalWeather.managed(level))
        {
            chunk.removeAttached(CLIMATE);
            return;
        }
        final var data = GeneratedChunkData.watcherClimate(chunk);
        if (data.isPresent()) chunk.setAttached(CLIMATE, data.get());
        else chunk.removeAttached(CLIMATE);
    }

    static void syncPlayer(ServerPlayer player)
    {
        var level = player.level();
        Model next;
        if (SurvivalWeather.managed(level))
        {
            float scale = ClimateModels.get(level).hemisphereScale();
            long seed = WeatherSchedule.climateSeed(level.getSeed());
            var date = CalendarSystem.now(level);
            long segmentId = Math.floorDiv(date.ticks(), 66_000L), day = date.ticks() / CalendarDate.DAY;
            var current = WeatherSchedule.segment(seed, segmentId);
            var following = WeatherSchedule.segment(seed, segmentId + 1);
            next = new Model(true, SurvivalWeather.enabled(level), segmentId, current.left(), current.length(), current.intensity(),
                following.left(), following.length(), following.intensity(), day, WeatherClimateMath.dailyNoise(seed, day),
                WeatherClimateMath.dailyNoise(seed, day + 1), scale, WeatherSchedule.fog(seed, day), WeatherSchedule.fog(seed, day + 1));
        }
        else next = new Model(false, false, 0, 0, 1, 0, 0, 1, 0, 0, 0, 0, CalendarDate.TEMPERATURE_SCALE, 0, 0);
        AttachmentTarget target = (AttachmentTarget) player;
        final StampedModel stamp = new StampedModel(level.dimension().identifier(), next);
        if (!stamp.equals(target.getAttached(MODEL))) target.setAttached(MODEL, stamp);
        final var now = CalendarSystem.now(level);
        final var blowing = SurvivalWeather.wind(level, player.blockPosition(), now.ticks(), now.daysInMonth());
        final Wind wind = new Wind(Math.round(blowing.x * 256), Math.round(blowing.y * 256));
        final StampedWind stampWind = new StampedWind(level.dimension().identifier(), wind);
        if (!stampWind.equals(target.getAttached(WIND))) target.setAttached(WIND, stampWind);
    }

    /** Weather at one position. Positive intensity means that rain or snow falls there. */
    record Local(float intensity, float rainfall, float temperature) {}

    /** Null when the required chunk or calendar has not arrived. */
    static Local local(Player player, ChunkAccess chunk, BlockPos pos)
    {
        final Model model = model(player);
        final CalendarDate date = CalendarSystem.clientDate(player).orElse(null);
        final LegacyClimate climate = localClimate(chunk);
        if (model == null || !model.managed() || date == null || climate == null) return null;
        Geology.Climate local = climate.climate(pos.getX(), pos.getZ(), 0);
        long ticksInYear = 12L * date.daysInMonth() * CalendarDate.DAY;
        float rainfall = SurvivalClimate.seasonalRainfall(local.rainfall(), local.rainfallVariance(), (float) (date.ticks() % ticksInYear) / ticksInYear);
        long segment = Math.floorDiv(date.ticks(), 66_000L);
        WeatherSchedule.RainSegment rain = segment == model.segmentId() ? new WeatherSchedule.RainSegment(model.left(), model.length(), model.intensity())
            : segment == model.segmentId() + 1 ? new WeatherSchedule.RainSegment(model.nextLeft(), model.nextLength(), model.nextIntensity()) : null;
        long day = date.ticks() / CalendarDate.DAY;
        if (rain == null || day < model.day() || day > model.day() + 1) return null;
        final float intensity = (model.enabled() ? WeatherSchedule.evaluate(rain, date.ticks()) : -1) - net.minecraft.util.Mth.clampedMap(rainfall, 0f, 500f, 1f, 0f);
        return new Local(intensity, rainfall,
            WeatherClimateMath.temperatureNoise(pos, date, local.temperature(), model.temperatureScale(), day == model.day() ? model.dailyNoise() : model.nextDailyNoise()));
    }

    /** Empty means the normal dimension or that the required chunk snapshot has not arrived. */
    public static Optional<Biome.Precipitation> precipitation(Player player, ChunkAccess chunk, BlockPos pos)
    {
        final Model model = model(player);
        if (model == null || !model.managed()) return Optional.empty();
        if (!model.enabled()) return Optional.of(Biome.Precipitation.NONE);
        final Local local = local(player, chunk, pos);
        if (local == null) return Optional.empty();
        return Optional.of(local.intensity() <= 0 ? Biome.Precipitation.NONE : local.temperature() > 0 ? Biome.Precipitation.RAIN : Biome.Precipitation.SNOW);
    }

    /** How thick morning fog is on this day, from 0 to 1 before local influences. */
    static float fogOn(Player player, long day)
    {
        final Model model = model(player);
        return model == null || !model.managed() ? 0 : day == model.day() ? model.fog() : day == model.day() + 1 ? model.nextFog() : 0;
    }
    private WeatherClientClimate() {}
}

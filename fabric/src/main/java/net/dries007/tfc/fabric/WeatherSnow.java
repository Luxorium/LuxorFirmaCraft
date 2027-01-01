/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.*;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.village.poi.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
import net.dries007.tfc.fabric.mixin.WeatherPoiStorageAccessor;
import net.dries007.tfc.fabric.mixin.WeatherPoiTypesAccessor;

/** Chunk weather simulation, with independent migrated cursor and climate POIs. */
public final class WeatherSnow
{
    private static final TagKey<Block> SNOW_PILE = TagKey.create(Registries.BLOCK, LFC.id("can_be_snow_piled"));
    private static final TagKey<Block> NO_ICICLES = TagKey.create(Registries.BLOCK, LFC.id("no_icicle_generation"));
    private static final TagKey<Block> ICE_PILE = TagKey.create(Registries.BLOCK, LFC.id("can_be_ice_piled"));
    private static final Map<LevelChunk, byte[]> ORDER = new WeakHashMap<>();
    private static final Map<ServerLevel, LinkedHashSet<ChunkPos>> STALE = new WeakHashMap<>();
    private static Holder<PoiType> climate;
    public record Cursor(long lastRandomTick, byte nextSnowPosition)
    {
        static final Codec<Cursor> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("lastRandomTick").forGetter(Cursor::lastRandomTick),
            Codec.BYTE.fieldOf("nextSnowPosition").forGetter(Cursor::nextSnowPosition)).apply(i, Cursor::new));
    }
    private static final AttachmentType<Cursor> DATA = AttachmentRegistry.createPersistent(LFC.id("weather_chunk"), Cursor.CODEC);
    public static void register()
    {
        WeatherSnowConfig.register();
        Set<BlockState> states = new HashSet<>();
        for (Block b : List.of(Blocks.SNOW, Blocks.ICE, WeatherPiles.snow(), WeatherPiles.ice(), LFC.block("icicle"))) states.addAll(b.getStateDefinition().getPossibleStates());
        climate = Registry.registerForHolder(BuiltInRegistries.POINT_OF_INTEREST_TYPE, LFC.id("climate"), new PoiType(Set.copyOf(states), 0, 1));
        WeatherPoiTypesAccessor.tfc$registerBlockStates(climate, states);
        ServerTickEvents.END_LEVEL_TICK.register(WeatherSnow::catchUp);
    }
    static Cursor cursor(LevelChunk chunk)
    {
        Cursor cursor = chunk.getAttached(DATA);
        if (cursor != null) return cursor;
        CompoundTag old = LegacyChunkData.get(chunk).or(() -> GeneratedChunkData.get(chunk)).orElseGet(CompoundTag::new);
        cursor = new Cursor(old.getLongOr("lastRandomTick", Integer.MIN_VALUE), old.getByteOr("nextSnowPosition", (byte) 0));
        chunk.setAttached(DATA, cursor);
        chunk.markUnsaved();
        return cursor;
    }
    private static void save(LevelChunk chunk, long time, byte position)
    {
        chunk.setAttached(DATA, new Cursor(time, position));
        chunk.markUnsaved();
    }
    private static BlockPos sequential(ServerLevel level, LevelChunk chunk, Cursor c)
    {
        byte[] order = ORDER.computeIfAbsent(chunk, k -> {
            byte[] values = new byte[256]; for (int i = 0; i < 256; i++) values[i] = (byte)(i - 128);
            Random random = new Random();
            for (int i = 255; i > 0; i--) { int j = random.nextInt(i + 1); byte a = values[i]; values[i] = values[j]; values[j] = a; }
            return values;
        });
        int value = order[c.nextSnowPosition() - Byte.MIN_VALUE] & 255;
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, chunk.getPos().getBlockAt(value & 15, 0, value >> 4));
    }
    private static BlockPos random(ServerLevel level, ChunkPos pos)
    { return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, level.getBlockRandomPos(pos.getMinBlockX(), 0, pos.getMinBlockZ(), 15)); }
    private static float averageRain(ServerLevel level, BlockPos pos, long from, long to, int days)
    {
        float sum = 0;
        for (int i = 0; i < 4; i++) sum += SurvivalWeather.rainfall(level, pos, from + (to - from) * i / 3, days);
        return sum / 4;
    }
    public static void tickChunk(ServerLevel level, LevelChunk chunk)
    {
        if (!SurvivalWeather.managed(level) || !SurvivalWeather.enabled(level)) return;
        Cursor c = cursor(chunk); long now = CalendarSystem.playerTicks(level);
        if (now - c.lastRandomTick() > 4000) { STALE.computeIfAbsent(level, key -> new LinkedHashSet<>()).add(chunk.getPos()); return; }
        BlockPos at = sequential(level, chunk, c), sample = random(level, chunk.getPos());
        CalendarDate date = CalendarSystem.now(level);
        float rain = averageRain(level, sample, c.lastRandomTick(), now, date.daysInMonth());
        byte next = c.nextSnowPosition();
        if (level.getRandom().nextInt(TFCConfig.SERVER.ticksPerSnowAccumulation.get()) == 0)
        {
            if (SurvivalClimate.temperature(level, at) < -2 && SurvivalWeather.precipitating(SurvivalWeather.rain(level.getSeed(), date.ticks()), rain))
            { accumulate(level, at); next++; }
            else if (SurvivalClimate.temperature(level, sample) > 2 && level.getRandom().nextInt(TFCConfig.SERVER.snowMeltMultiplier.get()) == 0) melt(level, chunk.getPos(), 1);
        }
        save(chunk, now, next);
    }
    private static void catchUp(ServerLevel level)
    {
        var pending = STALE.get(level);
        if (pending == null || pending.isEmpty() || !SurvivalWeather.enabled(level)) return;
        var iterator = pending.iterator();
        for (int processed = 0; iterator.hasNext() && processed < WeatherSnowConfig.maxChunks(); )
        {
            ChunkPos pos = iterator.next(); iterator.remove();
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
            if (chunk == null || !level.getChunkSource().isPositionTicking(pos.pack())) continue;
            processed++; Cursor c = cursor(chunk); long now = CalendarSystem.playerTicks(level), elapsed = now - c.lastRandomTick();
            if (elapsed <= 4000) continue;
            CalendarDate date = CalendarSystem.now(level);
            BlockPos target = sequential(level, chunk, c), sample = random(level, pos);
            float rain = averageRain(level, sample, c.lastRandomTick(), now, date.daysInMonth());
            final int interval = TFCConfig.SERVER.ticksPerSnowAccumulation.get();
            final int accumulation = 1 + 4000 / interval;
            final int melting = 1 + (int) (4000L / ((long) interval * TFCConfig.SERVER.snowMeltMultiplier.get()));
            int change = 0;
            for (long t = date.ticks() - Math.min(192000, elapsed); t < date.ticks(); )
            {
                t += 4000;
                float temperature = Math.max(SurvivalClimate.temperatureAt(level, target, t, date.daysInMonth()), SurvivalClimate.temperatureAt(level, sample, t, date.daysInMonth()));
                if (temperature > 2) change -= melting;
                else if (temperature < -2 && SurvivalWeather.precipitating(SurvivalWeather.rain(level.getSeed(), t), rain)) change += (int)(accumulation * Mth.clampedMap(temperature, -2, -12, .5f, 1));
            }
            byte next = c.nextSnowPosition();
            if (change > 0)
            {
                int updates = Math.max(0, Math.min(WeatherSnowConfig.maxUpdates(), Math.min(256 - records(level, pos).size(), change)));
                for (int i = 0; i < updates; i++) { accumulate(level, sequential(level, chunk, new Cursor(now, next))); next++; }
            }
            else if (change < 0) melt(level, pos, (int)Math.min(WeatherSnowConfig.maxUpdates(), -(long)change * Math.max(elapsed / 192000, 1)));
            save(chunk, now, next);
        }
    }
    private static List<PoiRecord> records(ServerLevel level, ChunkPos pos)
    {
        List<PoiRecord> result = new ArrayList<>();
        var storage = (WeatherPoiStorageAccessor) level.getPoiManager();
        for (int y = level.getMinSectionY(); y <= level.getMaxSectionY(); y++)
        {
            var section = storage.tfc$getOrLoad(SectionPos.asLong(pos.x(), y, pos.z()));
            if (section.isPresent() && section.get() instanceof PoiSection poi)
                poi.getRecords(type -> type == climate, PoiManager.Occupancy.ANY).forEach(result::add);
        }
        return result;
    }
    static void melt(ServerLevel level, ChunkPos pos, int amount)
    {
        var storage = (WeatherPoiStorageAccessor) level.getPoiManager();
        for (int y = level.getMinSectionY(); y <= level.getMaxSectionY() && amount > 0; y++)
        {
            var section = storage.tfc$getOrLoad(SectionPos.asLong(pos.x(), y, pos.z()));
            if (section.isEmpty() || !(section.get() instanceof PoiSection poi)) continue;
            List<PoiRecord> entries = new ArrayList<>(poi.getRecords(type -> type == climate, PoiManager.Occupancy.ANY).toList());
            while (amount > 0 && !entries.isEmpty())
            { int index = level.getRandom().nextInt(entries.size()); removeAt(level, entries.remove(index).getPos()); amount--; }
        }
    }
    static void removeAt(ServerLevel level, BlockPos pos)
    {
        BlockState state = level.getBlockState(pos);
        if (WeatherPiles.isPile(state)) { WeatherPiles.breakPile(level, pos, state); return; }
        if (state.is(Blocks.SNOW))
        {
            int layers = state.getValue(SnowLayerBlock.LAYERS);
            if (layers > 1) level.setBlock(pos, state.setValue(SnowLayerBlock.LAYERS, layers - 1), 3); else level.removeBlock(pos, false);
        }
        else if (state.is(Blocks.ICE))
        {
            BlockState below = level.getBlockState(pos.below());
            if ((below.isSolid() || below.liquid())) level.setBlock(pos, Blocks.WATER.defaultBlockState(), 3);
            else level.removeBlock(pos, false);
        }
        else if (state.is(LFC.block("icicle")))
        {
            BlockPos bottom = pos;
            while (level.getBlockState(bottom.below()).is(state.getBlock())) bottom = bottom.below();
            level.removeBlock(bottom, false); BlockState above = level.getBlockState(bottom.above());
            BooleanProperty tip = BooleanProperty.create("tip");
            if (above.is(state.getBlock()) && above.hasProperty(tip)) level.setBlock(bottom.above(), above.setValue(tip, true), 3);
        }
    }
    static void accumulate(ServerLevel level, BlockPos surface)
    {
        if (placeSnow(level, surface) || placeSnow(level, surface.below()) || placeSnow(level, surface.below(2))) return;
        BlockPos ground = surface.below(); BlockState state = level.getBlockState(ground);
        if (state.is(Blocks.ICE) || state.is(WeatherPiles.ice())) return;
        if (state.getFluidState().getType() != Fluids.WATER) { if (state.getBlock() instanceof LiquidBlock) return; ground = ground.below(); state = level.getBlockState(ground); }
        if (state.getFluidState().getType() == Fluids.WATER && (state.is(Blocks.WATER) || state.is(ICE_PILE)))
        {
            boolean edge = false;
            for (Direction d : Direction.Plane.HORIZONTAL) if (level.getFluidState(ground.relative(d)).getType() != Fluids.WATER) { edge = true; break; }
            if (edge)
            {
                BlockState above = level.getBlockState(ground.above());
                if (state.is(ICE_PILE) || above.is(ICE_PILE)) WeatherPiles.place(level, ground, state.is(ICE_PILE) ? state : Blocks.WATER.defaultBlockState(), above.is(ICE_PILE) ? above : null, true);
                else level.setBlock(ground, Blocks.ICE.defaultBlockState(), 3);
            }
        }
        if (level.getRandom().nextInt(16) == 0) placeIcicle(level, surface);
    }
    private static void placeIcicle(ServerLevel level, BlockPos surface)
    {
        Direction side = Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom());
        BlockPos candidate = surface.relative(side), chosen = null;
        int height = level.getHeight(Heightmap.Types.MOTION_BLOCKING, candidate.getX(), candidate.getZ()), found = 0;
        Block icicle = LFC.block("icicle");
        for (int i = 0; i < height && candidate.getY() <= level.getMaxY(); i++, candidate = candidate.above())
        {
            BlockState here = level.getBlockState(candidate), above = level.getBlockState(candidate.above());
            if (here.isAir() && (above.is(icicle) || above.isFaceSturdy(level, candidate.above(), Direction.DOWN)))
                if (level.getRandom().nextInt(++found) == 0) chosen = candidate;
        }
        if (chosen == null) return;
        long hash = 7189237951231L ^ ((long)surface.getX() * 501125321) ^ surface.getZ();
        int maxLength = 1 + ((int)(hash * 0x27d4eb2d) % 3);
        if (level.getBlockState(chosen.above(maxLength)).is(icicle)) return;
        BlockState above = level.getBlockState(chosen.above());
        if (above.is(net.minecraft.tags.BlockTags.ICE) || above.is(NO_ICICLES)) return;
        BooleanProperty tip = BooleanProperty.create("tip");
        if (above.is(icicle) && above.hasProperty(tip)) level.setBlock(chosen.above(), above.setValue(tip, false), 3 | 16);
        BlockState placed = icicle.defaultBlockState();
        if (placed.hasProperty(tip)) placed = placed.setValue(tip, true);
        level.setBlock(chosen, placed, 3);
    }

    private static boolean placeSnow(ServerLevel level, BlockPos initial)
    {
        BlockPos pos = initial; BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.SNOW) || state.is(WeatherPiles.snow()))
        {
            int seen = 0;
            for (Direction direction : Direction.Plane.HORIZONTAL)
            {
                BlockPos adjacent = initial.relative(direction); BlockState candidate = level.getBlockState(adjacent);
                if ((candidate.isAir() || candidate.is(SNOW_PILE)) && Blocks.SNOW.defaultBlockState().canSurvive(level, adjacent) && level.getRandom().nextInt(++seen) == 0) pos = adjacent;
            }
            state = level.getBlockState(pos);
        }
        if (pos.equals(initial) && !level.canSeeSky(pos)) return false;
        if (state.is(SNOW_PILE) && WeatherPiles.snow().defaultBlockState().canSurvive(level, pos))
        {
            BlockState above = level.getBlockState(pos.above());
            WeatherPiles.place(level, pos, state, above.is(SNOW_PILE) ? above : null, false);
            BlockState below = level.getBlockState(pos.below());
            if (below.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.SNOWY))
                level.setBlock(pos.below(), below.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SNOWY, true), 2);
            return true;
        }
        if (state.getBlock() instanceof Krummholz)
        {
            BlockPos p = pos; BlockState part = state;
            while (part.getBlock() instanceof Krummholz) { level.setBlock(p, part.setValue(Krummholz.SNOWY, true), 3); p = p.below(); part = level.getBlockState(p); }
        }
        else if (state.isAir() && Blocks.SNOW.defaultBlockState().canSurvive(level, pos)) { level.setBlock(pos, Blocks.SNOW.defaultBlockState(), 3); return true; }
        else state.getBlock().handlePrecipitation(state, level, pos, Biome.Precipitation.SNOW);
        return false;
    }
    private WeatherSnow() {}
}

/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.util.climate.ClimateRange;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

final class CropData extends BlockEntity
{
    private static final net.minecraft.tags.TagKey<net.minecraft.world.level.material.Fluid> HYDRATING = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID, LFC.id("hydrating"));
    private static final net.minecraft.tags.TagKey<Block> MORE = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, LFC.id("increases_soil_hydration"));
    private static final net.minecraft.tags.TagKey<Block> LESS = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, LFC.id("decreases_soil_hydration"));
    static BlockEntityType<CropData> type;
    private float growth, yield, expiry, n, p, k;
    private long tick = Integer.MIN_VALUE, lastGrowthTick = -1;

    CropData(BlockPos pos, BlockState state) { super(type, pos, state); }
    float yield() { return yield; }
    float growth() { return growth; }
    void resetForHarvest(float value) { growth = value; yield = 0; sync(); }
    void setGrowth(float value) { growth = Math.clamp(value, 0f, 1f); sync(); }
    private void sync()
    {
        setChanged();
        if (level instanceof ServerLevel server) server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    static void tick(Level level, BlockPos pos, BlockState state, CropData data)
    {
        if (!(level instanceof ServerLevel server) || !(state.getBlock() instanceof CropPlant crop)
            || crop.def.tall() && state.getValue(CropState.PART) == WildCropSeason.Part.TOP) return;
        final long now = CalendarSystem.playerTicks(server);
        if (data.lastGrowthTick == -1) data.lastGrowthTick = now;
        if (data.tick != Integer.MIN_VALUE && now - data.tick != 1) grow(server, pos, state, data);
        data.tick = now;
        data.setChanged();
    }

    static void grow(ServerLevel server, BlockPos pos, BlockState state, CropData data)
    {
        if (!(state.getBlock() instanceof CropPlant plant)
            || plant.def.tall() && state.getValue(CropState.PART) == WildCropSeason.Part.TOP) return;
        final long now = CalendarSystem.playerTicks(server);
        if (data.lastGrowthTick == -1) { data.lastGrowthTick = now; data.setChanged(); return; }
        long from = data.lastGrowthTick;
        while (from < now)
        {
            final long to = from + Math.min(now - from, 2L * CalendarDate.DAY);
            if (!growthStep(server, pos, state, data, from, to, now)) return;
            from = to;
        }
        plant.updateGrowth(server, pos, state, data);
        data.sync();
    }

    private static boolean growthStep(ServerLevel server, BlockPos pos, BlockState state, CropData data, long from, long to, long now)
    {
        final Level level = server;
        final CropPlant plant = (CropPlant) state.getBlock();
        final var def = plant.def;
        final long delta = to - from;
        final CalendarDate date = CalendarSystem.now(server);
        final float rate = server.getServer().clockManager().getInstance(server.registryAccess().getOrThrow(net.minecraft.world.clock.WorldClocks.OVERWORLD)).rate();
        final long startCalendar = date.ticks() + (long) ((double) rate * (from - now));
        final long endCalendar = date.ticks() + (long) ((double) rate * (to - now));
        final int startHydration = hydrationAt(server, pos.below(), startCalendar, date.daysInMonth());
        final int endHydration = hydrationAt(server, pos.below(), endCalendar, date.daysInMonth());
        final float startTemp = SurvivalClimate.temperatureAt(server, pos, startCalendar, date.daysInMonth());
        final float endTemp = SurvivalClimate.temperatureAt(server, pos, endCalendar, date.daysInMonth());
        final ClimateRange climate = ClimateRange.MANAGER.get(LFC.id("crop/" + def.name()));
        final boolean growing = climate == null || climate.checkBoth(startHydration, startTemp, false) && climate.checkBoth(endHydration, endTemp, false);
        final boolean healthy = growing || climate.checkBoth(startHydration, startTemp, true) && climate.checkBoth(endHydration, endTemp, true);
        final SoilFarmlandData soil = level.getBlockEntity(pos.below()) instanceof SoilFarmlandData farmland ? farmland : null;
        final float[] required = {def.n(), def.p(), def.k()};
        final float[] absorbed = {data.n, data.p, data.k};
        final SoilFarmlandData.Nutrient[] types = SoilFarmlandData.Nutrient.values();
        float consumed = 0, available = 0, totalPositive = 0;
        for (int i = 0; i < 3; i++)
        {
            final float need = Math.max(0, required[i]);
            totalPositive += need;
            if (soil != null && need > 0)
            {
                available += Math.min(need, soil.nutrient(types[i]));
                final float amount = Math.min(Math.max(0, need - absorbed[i]), (1f / (12 * CalendarDate.DAY)) * delta * need);
                final float taken = soil.consumeNutrient(types[i], amount);
                absorbed[i] += taken;
                consumed += taken;
            }
        }
        data.n = absorbed[0]; data.p = absorbed[1]; data.k = absorbed[2];
        final float progress = (server.getRandom().nextFloat() * (1.1f - 0.9f) + 0.9f) * delta * (1f / (24 * CalendarDate.DAY))
            + (totalPositive > 0 ? 0.5f * consumed / totalPositive : 0);
        final float oldGrowth = data.growth;
        final float limit = plant.growthLimit(server, pos, state);
        if (growing && data.growth < limit) data.growth = Math.min(limit, data.growth + progress);
        final float gained = Math.max(0, data.growth - oldGrowth);
        data.expiry += Math.max(0, progress - gained);
        final float totalRequired = (1f / (12 * CalendarDate.DAY)) * delta * Math.max(0, required[0])
            + (1f / (12 * CalendarDate.DAY)) * delta * Math.max(0, required[1])
            + (1f / (12 * CalendarDate.DAY)) * delta * Math.max(0, required[2]);
        final float satisfaction = gained <= 0 ? 1 : totalRequired <= 0 ? 0 : Math.min(1f, (progress / gained) * (available / totalRequired));
        data.yield = Math.min(1f, data.yield + gained * (0.2f + 0.8f * satisfaction));
        if (soil != null && gained > 0)
        {
            final float consumedFraction = totalRequired > 0 ? Math.clamp(consumed / totalRequired, 0f, 1f) : 0f;
            final float bonus = SoilFarmland.fertilityBonus(level.getBlockState(pos.below()));
            for (int i = 0; i < 3; i++) if (required[i] < 0)
                soil.setNutrient(types[i], soil.nutrient(types[i]) - required[i] * bonus * gained * (0.3f + 0.7f * consumedFraction));
        }
        if (!healthy || data.expiry >= 2f) { plant.die(server, pos, state, data.growth >= 1f); return false; }
        data.lastGrowthTick = now;
        return true;
    }

    private static int hydrationAt(ServerLevel level, BlockPos pos, long calendarTicks, int daysInMonth)
    {
        if (level.getFluidState(pos.above()).is(HYDRATING)) return 100;
        final var climate = Geology.climateAt(level, pos.getX(), pos.getZ());
        final var date = new CalendarDate(calendarTicks, daysInMonth);
        final int rain = Math.clamp((int) (SurvivalClimate.seasonalRainfall(climate.rainfall(), climate.rainfallVariance(), date.fractionOfYear()) / 10f), 0, 60);
        boolean nearWater = false;
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        search: for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) for (int y = -1; y <= 0; y++)
        {
            if (Math.max(Math.abs(x), Math.abs(z)) - 2 * y >= 5) continue;
            cursor.setWithOffset(pos, x, y, z);
            if (level.isLoaded(cursor) && level.getFluidState(cursor).is(HYDRATING)) { nearWater = true; break search; }
        }
        final BlockState below = level.getBlockState(pos.below());
        final float multiplier = below.is(MORE) ? 2f : below.is(LESS) ? .5f : 1f;
        return Math.clamp((int) ((rain + (nearWater ? 40 : 0)) * multiplier), 0, 100);
    }

    @Override protected void loadAdditional(ValueInput in)
    {
        super.loadAdditional(in);
        growth = Math.clamp(in.getFloatOr("growth", 0), 0f, 1f);
        yield = Math.clamp(in.getFloatOr("yield", 0), 0f, 1f);
        expiry = Math.max(0, in.getFloatOr("expiry", 0));
        n = Math.max(0, in.getFloatOr("n", 0)); p = Math.max(0, in.getFloatOr("p", 0)); k = Math.max(0, in.getFloatOr("k", 0));
        tick = in.getLongOr("tick", Integer.MIN_VALUE); lastGrowthTick = in.getLongOr("lastGrowthTick", -1);
    }
    @Override protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out);
        out.putFloat("growth", growth); out.putFloat("yield", yield); out.putFloat("expiry", expiry);
        out.putFloat("n", n); out.putFloat("p", p); out.putFloat("k", k);
        out.putLong("tick", tick); out.putLong("lastGrowthTick", lastGrowthTick);
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) { return saveCustomOnly(registries); }
}

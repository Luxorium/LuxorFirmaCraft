/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.dries007.tfc.fabric.util.climate.ClimateRange;

/** What a hoe tells about farmland, crops, berry bushes and fruit trees. */
final class FarmInspectionHoe
{
    private final Level level;
    private final ServerLevel server;
    private final Player player;
    private final List<Component> lines;

    private FarmInspectionHoe(ServerLevel level, Player player, List<Component> lines) { this.server = level; this.level = level; this.player = player; this.lines = lines; }

    static void add(ServerLevel level, Player player, BlockPos pos, List<Component> lines) { new FarmInspectionHoe(level, player, lines).add(pos); }

    private void add(BlockPos pos)
    {
        final BlockState state = level.getBlockState(pos);
        final Block block = state.getBlock();
        if (block instanceof SoilFarmland)
        {
            if (!(level.getBlockEntity(pos) instanceof SoilFarmlandData soil)) return;
            line(farmlandHydration(pos));
            nutrients(soil);
        }
        else if (block instanceof CropPlant crop)
        {
            if (crop.def.tall() && state.getValue(CropState.PART) == WildCropSeason.Part.TOP) pos = pos.below();
            final ClimateRange range = range("crop/" + crop.def.name());
            line(instantTemperature(pos, range));
            line(cropHydration(pos.below(), range));
            if (level.getBlockEntity(pos.below()) instanceof SoilFarmlandData soil) nutrients(soil);
            else if (level.getBlockEntity(pos.below(2)) instanceof SoilFarmlandData soil) nutrients(soil);
            if (level.getBlockEntity(pos) instanceof CropData data && data.growth() >= 1) key("farmland.mature");
        }
        else if (block instanceof CropDead crop)
        {
            if (state.hasProperty(CropState.PART) && state.getValue(CropState.PART) == WildCropSeason.Part.TOP)
            {
                pos = pos.below();
                if (!(level.getBlockState(pos).getBlock() instanceof CropDead)) return;
            }
            final ClimateRange range = range("crop/" + crop.def.name());
            line(cropHydration(pos.below(), range));
            line(instantTemperature(pos, range));
            if (level.getBlockState(pos).getValue(CropState.MATURE)) key("farmland.mature");
        }
        else if (block instanceof CranberryBush)
        {
            if (state.getFluidState().isEmpty()) key("berry_bush.not_underwater");
            line(averageTemperature(pos.below(), range("plant/cranberry_bush")));
        }
        else if (block instanceof BerryPlants.Bush bush) { if (level.getBlockEntity(pos) instanceof BerryData data) rooted(data.stem, data.stem.below(), range("plant/" + bush.name + "_bush")); }
        else if (block instanceof BananaPlants.Plant) { if (level.getBlockEntity(pos) instanceof BerryData data) rooted(data.stem, data.stem, range("plant/banana_tree")); }
        else if (block instanceof BerryBranch.Leaves leaves)
        {
            final BlockPos stem = level.getBlockEntity(pos) instanceof BerryData data ? data.stem : pos;
            rooted(stem, stem, range("plant/" + leaves.name + "_tree"));
        }
        else if (block instanceof BerryBranch.Sapling sapling) sapling(pos, state, sapling.name);
        else if (block instanceof BananaPlants.Sapling) sapling(pos, state, "banana");
        else if (block instanceof BerryBranch branch)
        {
            if (level.getBlockEntity(pos) instanceof BerryData data)
            {
                final ClimateRange range = range("plant/" + branch.name + "_tree");
                line(cropHydration(data.stem.below(), range));
                line(averageTemperature(data.stem.below(), range));
            }
            else key("fruit_tree.check_leaves");
            if (BerryBranch.maySplice(level, pos.above(), level.getBlockState(pos.above()))) key("fruit_tree.sapling_splice");
            key(branch.growing ? "fruit_tree.growing" : "fruit_tree.done_growing");
        }
    }

    private void sapling(BlockPos pos, BlockState state, String name)
    {
        if (!(level.getBlockEntity(pos) instanceof BerryData data)) return;
        rooted(data.stem, data.stem, range("plant/" + name + "_tree"));
        key(BerryPlants.season(name, CalendarSystem.now(server), pos) == BerryPlants.Life.DORMANT ? "fruit_tree.sapling_wrong_month" : "fruit_tree.growing");
        if (BerryBranch.maySplice(level, pos, state)) key("fruit_tree.sapling_splice");
    }

    private void rooted(BlockPos stem, BlockPos temperature, ClimateRange range)
    {
        final Geology.Climate climate = climate(stem);
        if (climate != null) line(hydration(SoilHydration.of(level, stem.below(), SoilHydration.rain(climate.rainfall())), range));
        line(averageTemperature(temperature, range));
    }

    private void line(Component line) { if (line != null) lines.add(line); }
    private void key(String key) { lines.add(Component.translatable("tfc.tooltip." + key)); }
    private void nutrients(SoilFarmlandData soil)
    {
        lines.add(Component.translatable("tfc.tooltip.farmland.nutrients", percent(soil.nutrient(SoilFarmlandData.Nutrient.NITROGEN)),
            percent(soil.nutrient(SoilFarmlandData.Nutrient.PHOSPHORUS)), percent(soil.nutrient(SoilFarmlandData.Nutrient.POTASSIUM))));
    }
    private static String percent(float value) { return String.format(Locale.ROOT, "%.2f", value * 100f); }
    private static ClimateRange range(String id)
    {
        final ClimateRange range = ClimateRange.MANAGER.get(LFC.id(id));
        return range == null ? ClimateRange.NOOP : range;
    }
    private Geology.Climate climate(BlockPos pos)
    {
        return level.hasChunkAt(pos) ? Geology.climateAt(server, pos.getX(), pos.getZ()) : null;
    }

    /** Hydration now, with the lowest and highest of the year. */
    private MutableComponent farmlandHydration(BlockPos soil)
    {
        final Geology.Climate climate = climate(soil);
        final Integer now = hydrationNow(soil);
        if (climate == null || now == null) return null;
        final float variance = Math.abs(climate.rainfallVariance());
        return Component.translatable("tfc.tooltip.farmland.hydration", now,
            SoilHydration.of(level, soil, SoilHydration.rain(climate.rainfall() * (1 - variance))),
            SoilHydration.of(level, soil, SoilHydration.rain(climate.rainfall() * (1 + variance))));
    }
    private Integer hydrationNow(BlockPos soil)
    {
        if (!level.hasChunkAt(soil)) return null;
        final CalendarDate date = CalendarSystem.now(server);
        return SoilHydration.of(level, soil, SoilHydration.rain(SurvivalWeather.rainfall(server, soil, date.ticks(), date.daysInMonth())));
    }
    private Component cropHydration(BlockPos soil, ClimateRange range)
    {
        final Integer now = hydrationNow(soil);
        if (now == null) return null;
        final MutableComponent text = level.getBlockEntity(soil) instanceof SoilFarmlandData ? farmlandHydration(soil) : null;
        return text == null ? hydration(now, range) : text.append(verdict(now, range));
    }
    private static Component hydration(int value, ClimateRange range)
    { return Component.translatable("tfc.tooltip.farmland.hydration_simple", value).append(verdict(value, range)); }
    private static Component verdict(int value, ClimateRange range)
    {
        return switch (range.checkHydration(value, false))
        {
            case VALID -> Component.translatable("tfc.tooltip.farmland.just_right");
            case LOW -> Component.translatable("tfc.tooltip.farmland.hydration_too_low", range.minHydration());
            case HIGH -> Component.translatable("tfc.tooltip.farmland.hydration_too_high", range.maxHydration());
        };
    }

    private Component instantTemperature(BlockPos pos, ClimateRange range)
    {
        return level.hasChunkAt(pos) ? temperature("tfc.tooltip.farmland.temperature", SurvivalClimate.temperature(server, pos), range) : null;
    }
    private Component averageTemperature(BlockPos pos, ClimateRange range)
    {
        final Geology.Climate climate = climate(pos);
        return climate == null ? null : temperature("tfc.tooltip.climate_average_temperature", SurvivalClimate.averageTemperature(pos.getY(), climate.temperature()), range);
    }
    private static Component degrees(float value) { return Component.literal(String.format(Locale.ROOT, "%.1f °C", value)); }
    private static Component temperature(String key, float value, ClimateRange range)
    {
        return Component.translatable(key, degrees(value)).append(switch (range.checkTemperature(value, false))
        {
            case VALID -> Component.translatable("tfc.tooltip.farmland.just_right");
            case LOW -> Component.translatable("tfc.tooltip.farmland.temperature_too_low", degrees(range.minTemperature()));
            case HIGH -> Component.translatable("tfc.tooltip.farmland.temperature_too_high", degrees(range.maxTemperature()));
        });
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnPlacementType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluid;

/** Datapack-backed spawn rules for the migrated fauna types. */
public final class SpawnFauna
{
    private static final TagKey<Fluid> ANY_WATER = TagKey.create(Registries.FLUID, Identifier.fromNamespaceAndPath("tfc", "any_infinite_water"));
    private static final SpawnPlacementType WATER = (level, pos, type) -> type != null && level.getWorldBorder().isWithinBounds(pos)
        && (level.getFluidState(pos).is(ANY_WATER) || level.getFluidState(pos).is(FluidTags.WATER))
        && !level.getBlockState(pos.above()).isRedstoneConductor(level, pos.above());

    public static void register()
    {
        land("donkey", DonkeyPort.TYPE);
        land("horse", HorsePort.TYPE);
        land("mule", MulePort.TYPE);
        land("dromedary_camel", CamelPort.DROMEDARY);
        land("bactrian_camel", CamelPort.BACTRIAN);
        land("penguin", MarinePenguin.TYPE);
        Poultry.TYPES.forEach(SpawnFauna::land);
        WildPrey.TYPES.forEach(SpawnFauna::land);
        WildPredators.TYPES.forEach(SpawnFauna::land);
        PackPredator.TYPES.forEach(SpawnFauna::land);
        AmphibiousAnimals.TYPES.forEach(SpawnFauna::land);
        VanillaWildlife.TYPES.forEach(SpawnFauna::land);
        SpawnPlacements.register(CrocodileAnimal.TYPE, SpawnPlacementTypes.NO_RESTRICTIONS, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            (entity, level, reason, pos, random) -> !natural(reason) || level.getFluidState(pos).is(net.minecraft.world.level.material.Fluids.WATER) && allows("crocodile", false, level, pos, random));
        HerdAnimal.TYPES.forEach(SpawnFauna::land);
        FreshwaterFishes.TYPES.forEach(SpawnFauna::water);
        AquaticExtras.TYPES.forEach(SpawnFauna::water);
        MarineAnimals.TYPES.forEach(SpawnFauna::water);
    }

    private static <T extends Mob> void land(String name, EntityType<T> type)
    {
        SpawnPlacements.register(type, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            (entity, level, reason, pos, random) -> !natural(reason) || allows(name, false, level, pos, random));
    }

    private static <T extends Mob> void water(String name, EntityType<T> type)
    {
        SpawnPlacements.register(type, WATER, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            (entity, level, reason, pos, random) -> !natural(reason) || allows(name, true, level, pos, random));
    }

    private static boolean natural(EntitySpawnReason reason)
    {
        return reason == EntitySpawnReason.NATURAL || reason == EntitySpawnReason.CHUNK_GENERATION;
    }

    static boolean allows(String name, boolean aquatic, ServerLevelAccessor level, BlockPos pos, RandomSource random)
    {
        final var fauna = net.dries007.tfc.fabric.common.entities.Fauna.MANAGER.get(LFC.id(name));
        if (fauna == null || random.nextInt(fauna.chance()) != 0) return false;
        if (aquatic)
        {
            final var fluid = level.getFluidState(pos);
            if (!(MarineAnimals.TYPES.containsKey(name) ? MarineAnimals.acceptsWater(name, fluid) : AquaticExtras.acceptsWater(name, fluid))) return false;
        }
        if (fauna.distanceBelowSeaLevel() != -1 && pos.getY() > level.getLevel().getSeaLevel() - fauna.distanceBelowSeaLevel()) return false;
        final WorldGenLevel world = level instanceof WorldGenLevel generation ? generation : level.getLevel();
        final var region = Geology.region(world);
        final var fallback = region.environment(pos.getX(), pos.getZ());
        final var env = GeneratedChunkData.loaded(world, pos.getX(), pos.getZ(), fallback).orElse(fallback);
        final float u = (pos.getX() & 15) / 16f, v = (pos.getZ() & 15) / 16f;
        final float rain = env.rainfall().getValue(u, v);
        final float water = Math.min(500f, rain + env.baseGroundwater().getValue(u, v));
        final float temp = env.temperature().getValue(u, v) - Math.clamp((pos.getY() - 63) * .16225f, 0f, 17.822f);
        final var date = CalendarSystem.now(level.getLevel());
        final int scale = region.settings == null ? GeologyRegion.SETTINGS.get("temperature_scale").getAsInt() : region.settings.temperatureScale();
        final boolean north = north(pos.getZ(), scale);
        final var local = north ? date.month() : date.month().plus(6);
        final float variance = env.rainfallVariance().getValue(u, v) * (north ? 1f : -1f);
        final var climate = new Vegetation.Climate(temp, water, rain, variance, pos.getY(), env.forestType());
        final var rules = fauna.climate();
        if (!climate.allows(rules, rules.isFuzzy(), random)) return false;
        if (fauna.solidGround() && !level.getBlockState(pos.below()).is(BlockTags.VALID_SPAWN)) return false;
        if (!fauna.months().isEmpty() && fauna.months().stream().noneMatch(month -> month.ordinal() == local.getValue() - 1)) return false;
        return fauna.maxBrightness() == -1 || level.getRawBrightness(pos, 0) <= fauna.maxBrightness();
    }
    static boolean north(int z, int scale)
    {
        if (scale <= 0) return true;
        final long adjusted = (long) z - scale / 2;
        return Math.floorMod(adjusted, 4L * scale) > 2L * scale;
    }
    private SpawnFauna() {}
}

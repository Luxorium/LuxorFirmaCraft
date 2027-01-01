/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;

/** The fourth ramming animal; WildPrey gives it the same herd, flight and charge behavior as boars, moose and wildebeest. */
final class Bison extends WildPrey
{
    static EntityType<Bison> TYPE;

    static void register()
    {
        final ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LFC.id("bison"));
        TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
            EntityType.Builder.of(Bison::new, MobCategory.CREATURE).sized(1.5f, 2f).clientTrackingRange(10).build(key));
        FabricDefaultAttributeRegistry.register(TYPE, Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 40)
            .add(Attributes.MOVEMENT_SPEED, 0.12).add(Attributes.ATTACK_DAMAGE, 6)
            .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.STEP_HEIGHT, 1));
        SpawnPlacements.register(TYPE, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Bison::canSpawn);
        LFC.item("spawn_egg/bison", props -> new SpawnEggItem(props.spawns(TYPE)));
        LFC.item("large_raw_hide", net.minecraft.world.item.Item::new);
        registerSound("entity.bison.ambient");
        registerSound("entity.bison.death");
        registerSound("entity.bison.hurt");
        registerSound("entity.bison.step");
        registerSound("entity.bison.attack");
        registerSound("entity.ramming.impact");
    }

    private static void registerSound(String name)
    {
        final var id = LFC.id(name);
        Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    private static boolean canSpawn(EntityType<Bison> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random)
    {
        if (reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.CHUNK_GENERATION) return true;
        final WorldGenLevel world = level instanceof WorldGenLevel generation ? generation : level.getLevel();
        final var fauna = net.dries007.tfc.fabric.common.entities.Fauna.MANAGER.get(LFC.id("bison"));
        if (fauna == null) return false;
        if (random.nextInt(Math.max(1, fauna.chance())) != 0) return false;
        if (fauna.solidGround() && !level.getBlockState(pos.below()).is(BlockTags.VALID_SPAWN)) return false;
        if (fauna.maxBrightness() >= 0 && level.getRawBrightness(pos, 0) > fauna.maxBrightness()) return false;
        if (fauna.distanceBelowSeaLevel() >= 0 && pos.getY() > level.getLevel().getSeaLevel() - fauna.distanceBelowSeaLevel()) return false;
        if (!fauna.months().isEmpty())
        {
            final int month = CalendarSystem.now(level.getLevel()).localMonth(pos.getZ()).getValue() - 1;
            if (fauna.months().stream().noneMatch(value -> value.ordinal() == month)) return false;
        }
        final var climate = Geology.climateAt(world, pos.getX(), pos.getZ());
        final var rules = fauna.climate();
        final float groundwater = rules.ignoresRivers() ? climate.rainfall() : Geology.averageGroundwater(world, pos.getX(), pos.getZ());
        final float temperature = climate.temperature() - Math.clamp((pos.getY() - 63) * 0.16225f, 0f, 17.822f);
        final var forest = Geology.region(world).environment(pos.getX(), pos.getZ()).forestType();
        final int density = forest.getDensity();
        float rainVariance = climate.rainfallVariance();
        if (rules.isRainVarianceAbsolute()) rainVariance = Math.abs(rainVariance);
        else if (!CalendarSystem.now(level.getLevel()).localMonth(pos.getZ()).equals(CalendarSystem.now(level.getLevel()).month())) rainVariance = -rainVariance;
        return temperature >= rules.getMinTemp() && temperature <= rules.getMaxTemp()
            && groundwater >= rules.getMinGroundwater() && groundwater <= rules.getMaxGroundwater()
            && rainVariance >= rules.getMinRainVariance() && rainVariance <= rules.getMaxRainVariance()
            && density >= rules.getMinForest() && density <= rules.getMaxForest()
            && (rules.getTypes().isEmpty() || rules.getTypes().contains(forest))
            && pos.getY() >= rules.getMinElevation() && pos.getY() <= rules.getMaxElevation();
    }

    Bison(EntityType<? extends Bison> type, Level level) { super(type, level); }

    @Override protected void readAdditionalSaveData(ValueInput input)
    {
        super.readAdditionalSaveData(input);
        // Alphas before 7.4 kept the time until the next charge here.
        input.getInt("tfc:ram_cooldown").ifPresent(ticks -> { if (ticks > 0) getBrain().setMemory(MemoryModuleType.RAM_COOLDOWN_TICKS, ticks); });
    }
}

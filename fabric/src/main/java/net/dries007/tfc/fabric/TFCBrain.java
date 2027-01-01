/* Adapted from TFCBrain and the TFC animal sensors, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import net.dries007.tfc.fabric.mixin.SensorTypeInvoker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.sensing.MobSensor;
import net.minecraft.world.entity.ai.sensing.Sensor;
import net.minecraft.world.entity.ai.sensing.SensorType;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.armadillo.Armadillo;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;

final class TFCBrain
{
    static final MemoryModuleType<BlockPos> NEST = memory("nest", Optional.empty());
    static final MemoryModuleType<GlobalPos> SMELLY_POS = memory("smelly_pos", Optional.of(GlobalPos.CODEC));
    static final MemoryModuleType<PackPredator> ALPHA = memory("alpha", Optional.empty());
    static final MemoryModuleType<Integer> WAKEUP_TICKS = memory("wakeup_ticks", Optional.of(Codec.INT));

    static final SensorType<Tempt> TEMPT = sensor("tempt", Tempt::new);
    static final SensorType<LivestockBrain.NearestNest> NEAREST_NEST = sensor("nearest_nest_box", LivestockBrain.NearestNest::new);
    static final SensorType<PackLeader> PACK_LEADER = sensor("pack_leader", PackLeader::new);
    static final SensorType<MobSensor<Armadillo>> SCARE = sensor("scare", () -> new MobSensor<>(5,
        (armadillo, other) -> armadillo.isScaredBy(other) && armadillo.closerThan(other, 6, 3),
        Armadillo::canStayRolledUp, MemoryModuleType.DANGER_DETECTED_RECENTLY, 100));

    private static final Brain.Provider<WildPredators> PREDATOR = Brain.provider(List.of(WAKEUP_TICKS), List.of(), mob -> List.of());
    private static final Brain.Provider<WildPredators> PACK = Brain.provider(List.of(WAKEUP_TICKS, ALPHA), List.of(PACK_LEADER, TEMPT), mob -> List.of());

    static void register()
    {
        PetBrain.register();
    }

    private static <T> MemoryModuleType<T> memory(String name, Optional<Codec<T>> codec)
    {
        return Registry.register(BuiltInRegistries.MEMORY_MODULE_TYPE, LFC.id(name), new MemoryModuleType<>(codec));
    }

    private static <S extends Sensor<?>> SensorType<S> sensor(String name, Supplier<S> factory)
    {
        return Registry.register(BuiltInRegistries.SENSOR_TYPE, LFC.id(name), SensorTypeInvoker.tfc$create(factory));
    }

    static Brain<WildPredators> predator(WildPredators mob, Brain.Packed packed)
    {
        return (mob instanceof PackPredator ? PACK : PREDATOR).makeBrain(mob, packed);
    }

    // The Schedule registry was removed. Goals consult the two activity transitions directly.
    enum Schedule
    {
        DIURNAL, NOCTURNAL;

        Activity at(long ticks)
        {
            boolean day = Math.floorMod(ticks, CalendarDate.DAY) < 11000;
            return day == (this == DIURNAL) ? PetBrain.HUNT : Activity.REST;
        }
    }

    static final class PackLeader extends Sensor<WildPredators>
    {
        PackLeader() { super(120); }

        @Override protected void doTick(ServerLevel level, WildPredators mob)
        {
            if (mob instanceof PackPredator pack) pack.findAlpha();
        }

        @Override public Set<MemoryModuleType<?>> requires() { return Set.of(ALPHA); }
    }

    static final class Tempt extends Sensor<PathfinderMob>
    {
        private static final TargetingConditions TARGET = TargetingConditions.forNonCombat().range(10).ignoreLineOfSight();

        @Override protected void doTick(ServerLevel level, PathfinderMob mob)
        {
            var player = level.players().stream()
                .filter(p -> !p.isSpectator() && TARGET.test(level, mob, p) && mob.closerThan(p, 10) && !mob.hasPassenger(p))
                .filter(p -> food(mob, p.getMainHandItem()) || food(mob, p.getOffhandItem()))
                .min(Comparator.comparingDouble(mob::distanceToSqr));
            if (player.isPresent()) mob.getBrain().setMemory(MemoryModuleType.TEMPTING_PLAYER, player.get());
            else mob.getBrain().eraseMemory(MemoryModuleType.TEMPTING_PLAYER);
        }

        private static boolean food(PathfinderMob mob, ItemStack food)
        {
            if (mob instanceof AmphibiousAnimals amphibian) return amphibian.isFood(food);
            if (mob instanceof PackPredator wolf) return wolf.isFood(food);
            return mob instanceof Animal animal && animal.isFood(food);
        }

        @Override public Set<MemoryModuleType<?>> requires() { return Set.of(MemoryModuleType.TEMPTING_PLAYER); }
    }

    private TFCBrain() {}
}

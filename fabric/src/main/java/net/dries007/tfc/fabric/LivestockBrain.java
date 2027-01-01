/* Adapted from TFC LivestockAi, OviparousAi, PreyAi and BreedBehavior, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.world.entity.ai.sensing.Sensor;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import com.google.common.collect.ImmutableList;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.ActivityData;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.*;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.sensing.SensorType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.camel.CamelAi;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.block.Block;

import net.dries007.tfc.fabric.mixin.WeatherPoiTypesAccessor;

/** What farm animals do all day: wander, flee, breed, follow food, and lay eggs. */
final class LivestockBrain
{
    private static final int AVOID_RANGE = 20 * 20;
    private static final UniformInt RETREAT = UniformInt.of(7 * 20, 22 * 20);
    static final List<MemoryModuleType<?>> MEMORIES = List.of(
        MemoryModuleType.LOOK_TARGET, MemoryModuleType.NEAREST_LIVING_ENTITIES, MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES,
        MemoryModuleType.WALK_TARGET, MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE, MemoryModuleType.PATH,
        MemoryModuleType.BREED_TARGET, MemoryModuleType.TEMPTING_PLAYER, MemoryModuleType.NEAREST_VISIBLE_ADULT,
        MemoryModuleType.TEMPTATION_COOLDOWN_TICKS, MemoryModuleType.AVOID_TARGET,
        MemoryModuleType.HURT_BY_ENTITY, MemoryModuleType.HURT_BY, MemoryModuleType.IS_PANICKING);
    private static final Brain.Provider<LivestockAnimal> HERD = Brain.provider(MEMORIES, List.of(SensorType.NEAREST_LIVING_ENTITIES,
        SensorType.NEAREST_PLAYERS, SensorType.NEAREST_ADULT, SensorType.HURT_BY, TFCBrain.TEMPT),
        mob -> List.of(core(), idle(), avoid()));
    private static final Brain.Provider<LivestockAnimal> BIRD = Brain.provider(MEMORIES, List.of(SensorType.NEAREST_LIVING_ENTITIES,
        SensorType.NEAREST_PLAYERS, SensorType.NEAREST_ADULT, SensorType.HURT_BY, TFCBrain.TEMPT, TFCBrain.NEAREST_NEST),
        mob -> List.of(core(), birdIdle(), avoid()));
    private static Holder<PoiType> nests;

    static void registerNest(Block block)
    {
        final Set<net.minecraft.world.level.block.state.BlockState> states = Set.copyOf(block.getStateDefinition().getPossibleStates());
        nests = Registry.registerForHolder(BuiltInRegistries.POINT_OF_INTEREST_TYPE, LFC.id("nest_box"), new PoiType(states, 1, 1));
        WeatherPoiTypesAccessor.tfc$registerBlockStates(nests, states);
    }

    /** Nests placed before birds searched this way are not listed as points of interest yet. */
    static void listNest(ServerLevel level, BlockPos pos)
    {
        final PoiManager manager = level.getPoiManager();
        if (!manager.exists(pos, type -> type.equals(nests))) manager.add(pos, nests);
    }

    static Brain<LivestockAnimal> make(LivestockAnimal animal, Brain.Packed packed)
    {
        final Brain.Provider<LivestockAnimal> provider = animal instanceof Poultry ? BIRD : HERD;
        final Brain<LivestockAnimal> brain = provider.makeBrain(animal, packed);
        brain.setCoreActivities(Set.of(Activity.CORE));
        brain.setDefaultActivity(Activity.IDLE);
        brain.useDefaultActivity();
        return brain;
    }

    /** Camels do the same at a camel's pace, and sit down now and then. */
    static Brain<Camel> makeCamel(Camel camel, Brain.Packed packed)
    {
        final var memories = new java.util.ArrayList<>(MEMORIES); memories.add(MemoryModuleType.GAZE_COOLDOWN_TICKS);
        final Brain.Provider<Camel> provider = Brain.provider(memories, ImmutableList.of(SensorType.NEAREST_LIVING_ENTITIES, SensorType.NEAREST_PLAYERS,
            SensorType.NEAREST_ITEMS, SensorType.NEAREST_ADULT, SensorType.HURT_BY, TFCBrain.TEMPT), mob -> List.of(
                ActivityData.create(Activity.CORE, 0, ImmutableList.of(new Swim<Camel>(0.8f), new LookAtTargetSink(45, 90), new MoveToTargetSink(),
                    new CountDownCooldownTicks(MemoryModuleType.TEMPTATION_COOLDOWN_TICKS), new CountDownCooldownTicks(MemoryModuleType.GAZE_COOLDOWN_TICKS))),
                ActivityData.create(Activity.IDLE, 0, ImmutableList.of(watchPlayers(), avoidPredators(), new Breed(2f), new CamelAi.CamelPanic(4f),
                    new FollowTemptation(e -> e.isBaby() ? 2.5f : 3.5f), BabyFollowAdult.create(UniformInt.of(5, 16), 2.5f),
                    new RandomLookAround(UniformInt.of(150, 250), 30f, 0f, 0f),
                    new RunOne<Camel>(Map.of(MemoryModuleType.WALK_TARGET, MemoryStatus.VALUE_ABSENT), ImmutableList.of(
                        Pair.of(BehaviorBuilder.triggerIf(java.util.function.Predicate.not(Camel::refuseToMove), RandomStroll.stroll(2f)), 1),
                        Pair.of(BehaviorBuilder.triggerIf(java.util.function.Predicate.not(Camel::refuseToMove), SetWalkTargetFromLookTarget.create(2f, 3)), 1),
                        Pair.of(new CamelAi.RandomSitting(20), 1), Pair.of(new DoNothing(30, 60), 1))))),
                ActivityData.create(Activity.AVOID, 10, ImmutableList.of(SetWalkTargetAwayFrom.entity(MemoryModuleType.AVOID_TARGET, 3.2f, 15, false),
                    new RunOne<Camel>(Map.of(MemoryModuleType.WALK_TARGET, MemoryStatus.VALUE_ABSENT), ImmutableList.of(
                        Pair.of(RandomStroll.stroll(2f), 1), Pair.of(SetWalkTargetFromLookTarget.create(2f, 3), 1), Pair.of(new DoNothing(30, 60), 1))),
                    SetEntityLookTargetSometimes.create(8f, UniformInt.of(30, 60)),
                    EraseMemoryIf.<LivingEntity>create(LivestockBrain::safe, MemoryModuleType.AVOID_TARGET)), MemoryModuleType.AVOID_TARGET)));
        final Brain<Camel> brain = provider.makeBrain(camel, packed);
        brain.setCoreActivities(Set.of(Activity.CORE));
        brain.setDefaultActivity(Activity.IDLE);
        brain.useDefaultActivity();
        return brain;
    }

    static void updateCamel(Camel camel) { camel.getBrain().setActiveActivityToFirstValid(List.of(Activity.AVOID, Activity.IDLE)); }

    static void update(LivestockAnimal animal)
    {
        animal.getBrain().setActiveActivityToFirstValid(List.of(Activity.AVOID, Activity.IDLE));
    }

    private static ActivityData<LivestockAnimal> core()
    {
        return ActivityData.create(Activity.CORE, 0, ImmutableList.of(new Swim<LivestockAnimal>(0.8f), new LookAtTargetSink(45, 90),
            new MoveToTargetSink(), new CountDownCooldownTicks(MemoryModuleType.TEMPTATION_COOLDOWN_TICKS)));
    }

    static <T extends LivestockAnimal> ActivityData<T> idle()
    {
        return ActivityData.create(Activity.IDLE, 0, ImmutableList.of(watchPlayers(), avoidPredators(), new Breed(1f),
            new AnimalPanic<LivestockAnimal>(2f), tempt(), followAdult(), wander()));
    }

    private static ActivityData<LivestockAnimal> birdIdle()
    {
        return ActivityData.create(Activity.IDLE, ImmutableList.of(Pair.of(0, watchPlayers()), Pair.of(0, avoidPredators()),
            Pair.of(0, new LayEgg()), Pair.of(1, new Breed(1f)), Pair.of(1, new AnimalPanic<LivestockAnimal>(2f)),
            Pair.of(2, tempt()), Pair.of(3, followAdult()), Pair.of(4, wander())));
    }

    static <T extends LivestockAnimal> ActivityData<T> avoid()
    {
        return ActivityData.create(Activity.AVOID, 10, ImmutableList.of(
            SetWalkTargetAwayFrom.entity(MemoryModuleType.AVOID_TARGET, 1.3f, 15, false), wander(),
            SetEntityLookTargetSometimes.create(8f, UniformInt.of(30, 60)),
            EraseMemoryIf.<LivingEntity>create(LivestockBrain::safe, MemoryModuleType.AVOID_TARGET)), MemoryModuleType.AVOID_TARGET);
    }

    static BehaviorControl<LivingEntity> watchPlayers() { return SetEntityLookTargetSometimes.create(net.minecraft.world.entity.EntityTypes.PLAYER, 6f, UniformInt.of(30, 60)); }
    static BehaviorControl<net.minecraft.world.entity.PathfinderMob> tempt() { return new FollowTemptation(mob -> mob.isBaby() ? 1.5f : 1.25f); }
    static BehaviorControl<LivingEntity> followAdult() { return BabyFollowAdult.create(UniformInt.of(5, 16), 1.25f); }

    static RunOne<LivestockAnimal> wander()
    {
        return new RunOne<>(Map.of(MemoryModuleType.WALK_TARGET, MemoryStatus.VALUE_ABSENT), ImmutableList.of(
            Pair.of(RandomStroll.stroll(1f), 1), Pair.of(SetWalkTargetFromLookTarget.create(1f, 3), 1), Pair.of(new DoNothing(30, 60), 1)));
    }

    private static OneShot<LivingEntity> avoidPredators()
    {
        final TagKey<EntityType<?>> predators = TagKey.create(Registries.ENTITY_TYPE, LFC.id("land_predators"));
        final TagKey<EntityType<?>> rammers = TagKey.create(Registries.ENTITY_TYPE, LFC.id("ramming_animals"));
        return BehaviorBuilder.create(instance -> instance.group(
            instance.present(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES), instance.absent(MemoryModuleType.AVOID_TARGET)
        ).apply(instance, (visible, avoiding) -> (level, mob, time) -> {
            final Optional<LivingEntity> closest = instance.get(visible).findClosest(other -> !(other instanceof Player)
                && (other.getType().builtInRegistryHolder().is(predators) || other.getType().builtInRegistryHolder().is(rammers)));
            closest.ifPresent(avoiding::set);
            return closest.isPresent();
        }));
    }

    private static boolean safe(LivingEntity animal)
    {
        return animal.getBrain().getMemory(MemoryModuleType.AVOID_TARGET).map(other -> other.distanceToSqr(animal) > AVOID_RANGE).orElse(true);
    }

    static void flee(LivestockAnimal animal, LivingEntity from)
    {
        final Brain<?> brain = animal.getBrain();
        brain.eraseMemory(MemoryModuleType.WALK_TARGET);
        brain.eraseMemory(MemoryModuleType.LOOK_TARGET);
        brain.setMemoryWithExpiry(MemoryModuleType.AVOID_TARGET, from, RETREAT.sample(animal.getRandom()));
    }

    /** An animal that is already running and gets hurt by something else turns away from that, and so do the others near it. */
    static void hurtBy(LivestockAnimal animal, LivingEntity attacker)
    {
        final Brain<?> brain = animal.getBrain();
        final LivingEntity avoided = brain.getMemory(MemoryModuleType.AVOID_TARGET).orElse(null);
        if (avoided == null || avoided.getType() == attacker.getType()) return;
        brain.setMemoryWithExpiry(MemoryModuleType.AVOID_TARGET, attacker, RETREAT.sample(animal.getRandom()));
        brain.getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES).ifPresent(near -> {
            for (LivingEntity other : near.findAll(e -> e.getType() == animal.getType()))
                if (other instanceof LivestockAnimal friend)
                    flee(friend, BehaviorUtils.getNearestTarget(friend, friend.getBrain().getMemory(MemoryModuleType.AVOID_TARGET), attacker));
        });
    }

    /** A male walks up to a willing female; if they are not together in time, he waits a day. */
    static final class Breed extends Behavior<Animal>
    {
        private final float speed;
        private long birth, next = -1;

        Breed(float speed)
        {
            super(Map.of(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES, MemoryStatus.VALUE_PRESENT, MemoryModuleType.BREED_TARGET, MemoryStatus.VALUE_ABSENT,
                MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED, MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED), 110);
            this.speed = speed;
        }

        private static boolean male(Animal animal) { return animal instanceof LivestockAnimal livestock ? livestock.male() : animal instanceof EquineMount mount && mount.tfcAnimal().male; }

        private static Optional<Animal> partner(Animal animal)
        {
            return animal.getBrain().getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES)
                .flatMap(near -> near.findClosest(other -> other instanceof Animal mate && animal.canMate(mate))).map(Animal.class::cast);
        }

        private static Animal target(Animal animal)
        {
            return animal.getBrain().getMemory(MemoryModuleType.BREED_TARGET).orElse(null) instanceof Animal mate ? mate : null;
        }

        @Override protected boolean checkExtraStartConditions(ServerLevel level, Animal animal)
        {
            if (level.getGameTime() <= next) return false;
            next = level.getGameTime() + 200;
            return male(animal) && partner(animal).isPresent();
        }

        @Override protected void start(ServerLevel level, Animal animal, long time)
        {
            final Animal mate = partner(animal).orElseThrow();
            animal.getBrain().setMemory(MemoryModuleType.BREED_TARGET, mate);
            mate.getBrain().setMemory(MemoryModuleType.BREED_TARGET, animal);
            BehaviorUtils.lockGazeAndWalkToEachOther(animal, mate, speed, 2);
            birth = time + 60 + animal.getRandom().nextInt(50);
        }

        @Override protected boolean canStillUse(ServerLevel level, Animal animal, long time)
        {
            final Animal mate = target(animal);
            return mate != null && mate.isAlive() && !male(mate) && animal.canMate(mate)
                && BehaviorUtils.entityIsVisible(animal.getBrain(), mate) && time <= birth;
        }

        @Override protected void tick(ServerLevel level, Animal animal, long time)
        {
            final Animal mate = target(animal);
            if (mate == null) return;
            BehaviorUtils.lockGazeAndWalkToEachOther(animal, mate, speed, 2);
            if (animal.closerThan(mate, 3) && time >= birth)
            {
                mate.getBreedOffspring(level, animal);
                animal.getBrain().eraseMemory(MemoryModuleType.BREED_TARGET);
                mate.getBrain().eraseMemory(MemoryModuleType.BREED_TARGET);
            }
        }

        @Override protected void stop(ServerLevel level, Animal animal, long time)
        {
            if (animal instanceof LivestockAnimal livestock) livestock.mated = CalendarSystem.playerTicks(level);
            else if (animal instanceof EquineMount mount) mount.tfcAnimal().mated = CalendarSystem.playerTicks(level);
            final Animal mate = target(animal);
            if (mate != null && target(mate) == animal) mate.getBrain().eraseMemory(MemoryModuleType.BREED_TARGET);
            animal.getBrain().eraseMemory(MemoryModuleType.BREED_TARGET);
            animal.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            animal.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
            birth = 0;
        }
    }

    static final class NearestNest extends Sensor<LivestockAnimal>
    {
        private final Map<BlockPos, Long> tried = new HashMap<>();

        @Override public Set<MemoryModuleType<?>> requires() { return Set.of(TFCBrain.NEST); }

        @Override protected void doTick(ServerLevel level, LivestockAnimal animal)
        {
            if (!(animal instanceof Poultry)) return;
            final var brain = animal.getBrain();
            if (!LayEgg.ready(level, animal))
            {
                brain.eraseMemory(TFCBrain.NEST);
                return;
            }
            if (brain.getMemory(TFCBrain.NEST).filter(pos -> LayEgg.room(level, pos)).isPresent()) return;
            brain.eraseMemory(TFCBrain.NEST);
            final long now = level.getGameTime();
            tried.values().removeIf(until -> until < now);
            final Set<BlockPos> found = level.getPoiManager().findAllClosestFirstWithType(type -> type.equals(nests), pos -> !tried.containsKey(pos),
                animal.blockPosition(), 48, PoiManager.Occupancy.ANY).map(Pair::getSecond).filter(pos -> LayEgg.room(level, pos)).limit(5).collect(Collectors.toSet());
            if (found.isEmpty()) return;
            for (BlockPos pos : found) tried.put(pos, now + 80);
            final var path = animal.getNavigation().createPath(found, 1);
            if (path != null && path.canReach()) brain.setMemory(TFCBrain.NEST, path.getTarget());
        }
    }

    /** Birds walk to a reachable nest. The nest box collects the egg. */
    private static final class LayEgg extends Behavior<LivestockAnimal>
    {
        private BlockPos target;
        private int remaining;

        LayEgg() { super(Map.of(TFCBrain.NEST, MemoryStatus.VALUE_PRESENT, MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED, MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED)); }

        private static boolean room(ServerLevel level, BlockPos pos)
        {
            return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof NestBox.Data nest && nest.hasRoom();
        }

        private static boolean ready(ServerLevel level, LivestockAnimal animal)
        {
            return animal instanceof Poultry bird && !bird.isPassenger() && bird.readyForEgg(level);
        }

        @Override protected boolean checkExtraStartConditions(ServerLevel level, LivestockAnimal animal)
        {
            target = animal.getBrain().getMemory(TFCBrain.NEST).orElse(null);
            return target != null && ready(level, animal) && room(level, target);
        }

        @Override protected void start(ServerLevel level, LivestockAnimal animal, long time)
        {
            remaining = 100;
            BehaviorUtils.setWalkAndLookTargetMemories(animal, target, 1f, 1);
        }

        @Override protected boolean canStillUse(ServerLevel level, LivestockAnimal animal, long time)
        {
            return target != null && remaining > 0 && ready(level, animal) && room(level, target);
        }

        @Override protected boolean timedOut(long time) { return false; }

        @Override protected void tick(ServerLevel level, LivestockAnimal animal, long time)
        {
            if (room(level, animal.blockPosition()))
            {
                Seat.sit(level, animal.blockPosition(), animal);
                animal.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                target = null;
                return;
            }
            // Far nests take a while to reach, so only count the time in which the bird gets nowhere.
            if (target.distToCenterSqr(animal.position()) < 2.25)
            {
                animal.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                animal.getMoveControl().setWantedPosition(target.getX() + 0.5, target.getY() + 0.4, target.getZ() + 0.5, 1);
                remaining--;
            }
            else if (animal.getBrain().hasMemoryValue(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE)) remaining -= 5;
            else
            {
                BehaviorUtils.setWalkAndLookTargetMemories(animal, target, 1f, 1);
                if (animal.getNavigation().isDone()) remaining--;
            }
        }

        @Override protected void stop(ServerLevel level, LivestockAnimal animal, long time) { animal.getBrain().eraseMemory(TFCBrain.NEST); target = null; remaining = 0; }
    }

    private LivestockBrain() {}
}

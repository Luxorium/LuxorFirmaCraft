/* Adapted from TFC AmphibianAi, PinnipedAI, AmphibianPlayDeadBehavior and related behaviors, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import com.google.common.collect.ImmutableList;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.ActivityData;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.*;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.sensing.SensorType;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** What turtles, seals and penguins do. Turtles and penguins play dead when hurt, seals swim or crawl away. */
final class AmphibianBrain
{
    private static final TagKey<EntityType<?>> SMALL_FISH = TagKey.create(Registries.ENTITY_TYPE, LFC.id("small_fish"));
    private static final TagKey<EntityType<?>> FRIENDS = TagKey.create(Registries.ENTITY_TYPE, LFC.id("turtle_friends"));
    private static final TagKey<EntityType<?>> OCEAN_PREDATORS = TagKey.create(Registries.ENTITY_TYPE, LFC.id("ocean_predators"));
    private static final TargetingConditions TEMPTING = TargetingConditions.forNonCombat().range(10).ignoreLineOfSight();
    private static final Brain.Provider<AmphibiousAnimals> PROVIDER = Brain.provider(
        List.of(MemoryModuleType.HUNTED_RECENTLY, MemoryModuleType.PLAY_DEAD_TICKS, MemoryModuleType.HOME, MemoryModuleType.HURT_BY_ENTITY, MemoryModuleType.TEMPTING_PLAYER,
            MemoryModuleType.TEMPTATION_COOLDOWN_TICKS, MemoryModuleType.BREED_TARGET, MemoryModuleType.IS_PANICKING, MemoryModuleType.ATTACK_TARGET, MemoryModuleType.ATTACK_COOLING_DOWN),
        List.of(SensorType.NEAREST_LIVING_ENTITIES, SensorType.NEAREST_ADULT, SensorType.HURT_BY), AmphibianBrain::activities);

    static Brain<AmphibiousAnimals> make(AmphibiousAnimals animal, Brain.Packed packed) { return PROVIDER.makeBrain(animal, packed); }

    private static List<ActivityData<AmphibiousAnimals>> activities(AmphibiousAnimals animal)
    {
        final List<ActivityData<AmphibiousAnimals>> result = new ArrayList<>();
        result.add(ActivityData.create(Activity.CORE, 0, ImmutableList.<BehaviorControl<? super AmphibiousAnimals>>of(
            new LookAtTargetSink(45, 90), new MoveToTargetSink(), new CountDownCooldownTicks(MemoryModuleType.TEMPTATION_COOLDOWN_TICKS))));
        final var idle = ImmutableList.<Pair<Integer, ? extends BehaviorControl<? super AmphibiousAnimals>>>builder();
        idle.add(Pair.of(0, lookAtFriends()));
        idle.add(Pair.of(2, new RunOne<AmphibiousAnimals>(List.of(
            Pair.of(BabyFollowAdult.create(UniformInt.of(15, 30), AmphibianBrain::chasing, MemoryModuleType.NEAREST_VISIBLE_ADULT, false), 1),
            Pair.of(new FollowTemptation(AmphibianBrain::speed), 1)))));
        idle.add(Pair.of(3, findWater()));
        idle.add(Pair.of(4, wander()));
        result.add(ActivityData.create(Activity.IDLE, idle.build()));
        if (animal.seal())
        {
            result.add(new ActivityData<>(Activity.AVOID, ImmutableList.<Pair<Integer, ? extends BehaviorControl<? super AmphibiousAnimals>>>of(
                Pair.of(10, flee()), Pair.of(11, returnHome(100 * 100)), Pair.of(12, wander())),
                Set.of(Pair.of(MemoryModuleType.HURT_BY_ENTITY, MemoryStatus.VALUE_PRESENT)), Set.of(MemoryModuleType.HURT_BY_ENTITY)));
        }
        else
        {
            result.add(new ActivityData<>(Activity.PLAY_DEAD, ImmutableList.of(Pair.of(0, new PlayDead())),
                Set.of(Pair.of(MemoryModuleType.PLAY_DEAD_TICKS, MemoryStatus.VALUE_PRESENT)), Set.of(MemoryModuleType.PLAY_DEAD_TICKS)));
        }
        result.add(ActivityData.create(Activity.FIGHT, 0, ImmutableList.<BehaviorControl<? super AmphibiousAnimals>>of(
            StopAttackingIfTargetInvalid.create(), SetWalkTargetFromAttackTargetIfTargetOutOfReach.create(AmphibianBrain::chasing), MeleeAttack.create(20),
            EraseMemoryIf.<AmphibiousAnimals>create(e -> e.getBrain().hasMemoryValue(MemoryModuleType.TEMPTING_PLAYER), MemoryModuleType.ATTACK_TARGET)), MemoryModuleType.ATTACK_TARGET));
        return result;
    }

    static void tick(AmphibiousAnimals animal, ServerLevel level)
    {
        final Brain<AmphibiousAnimals> brain = animal.getBrain();
        if ((animal.tickCount + animal.getId()) % 20 == 0) tempt(animal, level);
        brain.tick(level, animal);
        final Activity current = brain.getActiveNonCoreActivity().orElse(null);
        if (animal.seal())
        {
            if (current != Activity.AVOID) brain.setActiveActivityToFirstValid(List.of(Activity.AVOID, Activity.FIGHT, Activity.IDLE));
            return;
        }
        brain.getMemory(MemoryModuleType.PLAY_DEAD_TICKS).ifPresent(ticks -> {
            if (ticks > 0) brain.setMemory(MemoryModuleType.PLAY_DEAD_TICKS, ticks - 1);
            else
            {
                brain.eraseMemory(MemoryModuleType.PLAY_DEAD_TICKS);
                brain.eraseMemory(MemoryModuleType.HURT_BY_ENTITY);
                brain.useDefaultActivity();
            }
        });
        if (current != Activity.PLAY_DEAD) brain.setActiveActivityToFirstValid(List.of(Activity.PLAY_DEAD, Activity.FIGHT, Activity.IDLE));
    }

    /** The vanilla sensor only understands animals that can be bred, which these cannot. */
    private static void tempt(AmphibiousAnimals animal, ServerLevel level)
    {
        final var player = level.players().stream()
            .filter(p -> !p.isSpectator() && TEMPTING.test(level, animal, p) && animal.closerThan(p, 10) && !animal.hasPassenger(p))
            .filter(p -> animal.isFood(p.getMainHandItem()) || animal.isFood(p.getOffhandItem()))
            .min(Comparator.comparingDouble(animal::distanceToSqr));
        if (player.isPresent()) animal.getBrain().setMemory(MemoryModuleType.TEMPTING_PLAYER, player.get());
        else animal.getBrain().eraseMemory(MemoryModuleType.TEMPTING_PLAYER);
    }

    private static float speed(LivingEntity entity) { return entity.isInWater() ? .5f : .15f; }
    private static float chasing(LivingEntity entity) { return entity.isInWater() ? .6f : .17f; }
    private static float fleeing(LivingEntity entity) { return entity.isInWater() ? .8f : .2f; }

    private static GateBehavior<AmphibiousAnimals> wander()
    {
        return new GateBehavior<>(Map.of(MemoryModuleType.WALK_TARGET, MemoryStatus.VALUE_ABSENT), Set.of(), GateBehavior.OrderPolicy.ORDERED, GateBehavior.RunningPolicy.TRY_ALL, List.of(
            Pair.of(StartAttacking.<AmphibiousAnimals>create((level, animal) -> prey(animal)), 2),
            Pair.of(RandomStroll.swim(.5f), 2),
            Pair.of(RandomStroll.stroll(.15f, false), 2),
            Pair.of(SetWalkTargetFromLookTarget.create(AmphibianBrain::looksAtSameElement, AmphibianBrain::speed, 3), 3),
            Pair.of(new DoNothing(30, 60), 3),
            Pair.of(returnHome(100), 3)));
    }

    private static Optional<? extends LivingEntity> prey(AmphibiousAnimals animal)
    {
        if (animal.getBrain().hasMemoryValue(MemoryModuleType.HUNTED_RECENTLY)) return Optional.empty();
        return animal.getBrain().getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES)
            .flatMap(near -> near.findClosest(e -> e.isAlive() && e.getType().builtInRegistryHolder().is(SMALL_FISH)));
    }

    private static boolean looksAtSameElement(LivingEntity entity)
    {
        return entity.getBrain().getMemory(MemoryModuleType.LOOK_TARGET)
            .filter(target -> entity.level().getFluidState(target.currentBlockPosition()).is(FluidTags.WATER) == entity.isInWater()).isPresent();
    }

    private static OneShot<LivingEntity> lookAtFriends()
    {
        final int[] wait = {0};
        return BehaviorBuilder.create(i -> i.group(i.absent(MemoryModuleType.LOOK_TARGET), i.present(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES))
            .apply(i, (look, visible) -> (level, entity, time) -> {
                final var friend = i.get(visible).findClosest(e -> e.getType().builtInRegistryHolder().is(FRIENDS) && e.distanceToSqr(entity) <= 36);
                if (friend.isEmpty()) return false;
                if (wait[0] == 0) { wait[0] = 30 + level.getRandom().nextInt(31) - 1; return false; }
                if (--wait[0] > 0) return false;
                look.set(new EntityTracker(friend.get(), true));
                return true;
            }));
    }

    /** The game no longer has this behavior of its own. */
    private static OneShot<AmphibiousAnimals> findWater()
    {
        final long[] next = {0};
        return BehaviorBuilder.create(i -> i.group(i.absent(MemoryModuleType.ATTACK_TARGET), i.absent(MemoryModuleType.WALK_TARGET), i.registered(MemoryModuleType.LOOK_TARGET))
            .apply(i, (attack, walk, look) -> (level, animal, time) -> {
                if (level.getFluidState(animal.blockPosition()).is(FluidTags.WATER)) return false;
                if (time < next[0]) { next[0] = time + 22; return true; }
                final BlockPos origin = animal.blockPosition();
                BlockPos best = null, covered = null;
                for (BlockPos pos : BlockPos.withinManhattan(origin, 6))
                {
                    if (pos.getX() == origin.getX() && pos.getZ() == origin.getZ() || !level.getBlockState(pos).is(Blocks.WATER)) continue;
                    if (level.getBlockState(pos.above()).isAir()) { best = pos.immutable(); break; }
                    if (covered == null && !pos.closerToCenterThan(animal.position(), 1.5)) covered = pos.immutable();
                }
                if (best == null) best = covered;
                if (best != null)
                {
                    look.set(new BlockPosTracker(best));
                    walk.set(new WalkTarget(new BlockPosTracker(best), .15f, 0));
                }
                next[0] = time + 40;
                return true;
            }));
    }

    private static OneShot<AmphibiousAnimals> returnHome(int maxDistance)
    {
        final long[] next = {0};
        return BehaviorBuilder.create(i -> i.group(i.registered(MemoryModuleType.WALK_TARGET), i.present(MemoryModuleType.HOME))
            .apply(i, (walk, home) -> (level, animal, time) -> {
                final GlobalPos pos = i.get(home);
                if (!level.dimension().equals(pos.dimension()) || !pos.pos().closerToCenterThan(animal.position(), maxDistance)) return false;
                if (time > next[0]) { walk.set(new WalkTarget(pos.pos(), speed(animal), 5)); next[0] = time + 80; }
                return true;
            }));
    }

    /** Seals leave the water to get away from ocean predators, and go for the water otherwise. */
    private static OneShot<AmphibiousAnimals> flee()
    {
        return BehaviorBuilder.create(i -> i.group(i.registered(MemoryModuleType.WALK_TARGET), i.present(MemoryModuleType.HURT_BY_ENTITY))
            .apply(i, (walk, hurtBy) -> (level, animal, time) -> {
                final LivingEntity attacker = i.get(hurtBy);
                final Vec3 from = attacker.position(), here = animal.position();
                if (!here.closerThan(from, 16)) return false;
                final Optional<WalkTarget> current = i.tryGet(walk);
                if (current.isPresent() && current.get().getSpeedModifier() == fleeing(animal)
                    && current.get().getTarget().currentPosition().subtract(here).dot(from.subtract(here)) < 0) return false;
                final boolean ocean = attacker.getType().builtInRegistryHolder().is(OCEAN_PREDATORS);
                Vec3 land = null, water = null;
                for (int attempt = 0; attempt < 10; attempt++)
                {
                    final Vec3 to = DefaultRandomPos.getPosAway(animal, 10, 7, from);
                    if (to == null) continue;
                    final BlockPos pos = BlockPos.containing(to);
                    if (level.getFluidState(pos.above()).is(FluidTags.WATER))
                    {
                        water = farther(from, water == null ? here : water, to);
                        if (!ocean) break;
                    }
                    else if (!level.getBlockState(pos).isAir() && !level.getFluidState(pos).is(FluidTags.WATER))
                    {
                        land = farther(from, land == null ? here : land, to);
                        if (ocean) break;
                    }
                }
                final Vec3 best = ocean ? land != null ? land : water : water != null ? water : land;
                if (best == null) return false;
                walk.set(new WalkTarget(best, fleeing(animal), 0));
                return true;
            }));
    }

    private static Vec3 farther(Vec3 from, Vec3 a, Vec3 b) { return from.distanceToSqr(a) > from.distanceToSqr(b) ? a : b; }

    private static final class PlayDead extends Behavior<AmphibiousAnimals>
    {
        PlayDead() { super(Map.of(MemoryModuleType.PLAY_DEAD_TICKS, MemoryStatus.VALUE_PRESENT, MemoryModuleType.HURT_BY_ENTITY, MemoryStatus.VALUE_PRESENT), 200); }

        @Override protected boolean canStillUse(ServerLevel level, AmphibiousAnimals animal, long time) { return animal.getBrain().hasMemoryValue(MemoryModuleType.PLAY_DEAD_TICKS); }

        @Override protected void start(ServerLevel level, AmphibiousAnimals animal, long time)
        {
            animal.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            animal.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
            if (!animal.armored()) return;
            animal.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 0, false, false));
            animal.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 200, 2, false, false));
        }
    }

    private AmphibianBrain() {}
}

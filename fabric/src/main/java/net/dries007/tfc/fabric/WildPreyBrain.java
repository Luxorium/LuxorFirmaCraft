/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Map;
import java.util.Set;
import com.google.common.collect.ImmutableList;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.ActivityData;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.AnimalPanic;
import net.minecraft.world.entity.ai.behavior.BabyFollowAdult;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.CountDownCooldownTicks;
import net.minecraft.world.entity.ai.behavior.DoNothing;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.EraseMemoryIf;
import net.minecraft.world.entity.ai.behavior.LookAtTargetSink;
import net.minecraft.world.entity.ai.behavior.MoveToTargetSink;
import net.minecraft.world.entity.ai.behavior.RandomStroll;
import net.minecraft.world.entity.ai.behavior.RunOne;
import net.minecraft.world.entity.ai.behavior.SetEntityLookTargetSometimes;
import net.minecraft.world.entity.ai.behavior.SetWalkTargetAwayFrom;
import net.minecraft.world.entity.ai.behavior.SetWalkTargetFromLookTarget;
import net.minecraft.world.entity.ai.behavior.Swim;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.sensing.SensorType;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.phys.Vec3;

/** Source prey activities and the TFC prepare/charge ram behaviors on the native Brain scheduler. */
final class WildPreyBrain
{
    private static final TagKey<EntityType<?>> PREDATORS = TagKey.create(Registries.ENTITY_TYPE, LFC.id("land_predators"));
    private static final TagKey<EntityType<?>> RAMMERS = TagKey.create(Registries.ENTITY_TYPE, LFC.id("ramming_animals"));
    private static final TagKey<EntityType<?>> EXEMPT = TagKey.create(Registries.ENTITY_TYPE, LFC.id("not_rammed_by_rammers"));
    private static final TargetingConditions COMBAT = TargetingConditions.forCombat();
    static final Brain.Provider<WildPrey> PROVIDER = Brain.provider(List.of(
        MemoryModuleType.LOOK_TARGET, MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES, MemoryModuleType.NEAREST_LIVING_ENTITIES,
        MemoryModuleType.WALK_TARGET, MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE, MemoryModuleType.PATH,
        MemoryModuleType.AVOID_TARGET, MemoryModuleType.NEAREST_VISIBLE_ADULT, MemoryModuleType.IS_PANICKING,
        MemoryModuleType.RAM_COOLDOWN_TICKS, MemoryModuleType.RAM_TARGET, MemoryModuleType.HURT_BY, MemoryModuleType.HURT_BY_ENTITY, TFCBrain.SMELLY_POS),
        List.of(SensorType.NEAREST_LIVING_ENTITIES, SensorType.NEAREST_PLAYERS, SensorType.NEAREST_ADULT, SensorType.HURT_BY), WildPreyBrain::activities);

    private static List<ActivityData<WildPrey>> activities(WildPrey animal)
    {
        var core = ImmutableList.<Pair<Integer, ? extends net.minecraft.world.entity.ai.behavior.BehaviorControl<? super WildPrey>>>builder()
            .add(Pair.of(0, new Swim<WildPrey>(.7f)), Pair.of(0, new LookAtTargetSink(45, 90)), Pair.of(0, new MoveToTargetSink()));
        if (animal.ramming())
        {
            core.add(Pair.of(0, new CountDownCooldownTicks(MemoryModuleType.RAM_COOLDOWN_TICKS)));
            core.add(Pair.of(0, EraseMemoryIf.create(e -> e.getBrain().getMemory(MemoryModuleType.HURT_BY_ENTITY).map(a -> a.distanceToSqr(e) < 256).orElse(false), MemoryModuleType.RAM_COOLDOWN_TICKS)));
            core.add(Pair.of(0, EraseMemoryIf.create(e -> e.getBrain().getMemory(MemoryModuleType.HURT_BY_ENTITY).map(a -> a.distanceToSqr(e) >= 400).orElse(true), MemoryModuleType.HURT_BY_ENTITY)));
        }
        else core.add(Pair.of(0, new AnimalPanic<WildPrey>(2f)));
        var idle = ImmutableList.<Pair<Integer, ? extends net.minecraft.world.entity.ai.behavior.BehaviorControl<? super WildPrey>>>of(
            Pair.of(0, SetEntityLookTargetSometimes.create(EntityTypes.PLAYER, 6, UniformInt.of(30, 60))),
            Pair.of(1, new FindThreat()),
            Pair.of(2, BabyFollowAdult.create(UniformInt.of(5, 16), 1.25f)),
            Pair.of(3, idleMovement()));
        var avoid = ImmutableList.<Pair<Integer, ? extends net.minecraft.world.entity.ai.behavior.BehaviorControl<? super WildPrey>>>of(
            Pair.of(0, SetWalkTargetAwayFrom.entity(MemoryModuleType.AVOID_TARGET, 1.1f, 15, false)),
            Pair.of(0, idleMovement()), Pair.of(0, SetEntityLookTargetSometimes.create(8f, UniformInt.of(30, 60))),
            Pair.of(0, EraseMemoryIf.<WildPrey>create(e -> e.getBrain().getMemory(MemoryModuleType.AVOID_TARGET).map(a -> a.distanceToSqr(e) > 400).orElse(true), MemoryModuleType.AVOID_TARGET)));
        var result = new java.util.ArrayList<ActivityData<WildPrey>>();
        result.add(ActivityData.create(Activity.CORE, core.build()));
        result.add(ActivityData.create(Activity.IDLE, idle));
        result.add(new ActivityData<>(Activity.AVOID, avoid, Set.of(Pair.of(MemoryModuleType.AVOID_TARGET, MemoryStatus.VALUE_PRESENT)), Set.of(MemoryModuleType.AVOID_TARGET)));
        if (animal.ramming())
        {
            result.add(new ActivityData<>(Activity.RAM, ImmutableList.of(Pair.of(0, new Charge()), Pair.of(1, new Prepare())),
                Set.of(Pair.of(MemoryModuleType.RAM_COOLDOWN_TICKS, MemoryStatus.VALUE_ABSENT)), Set.of()));
        }
        return result;
    }
    private static RunOne<WildPrey> idleMovement()
    {
        return new RunOne<>(List.of(Pair.of(RandomStroll.stroll(1f), 1), Pair.of(SetWalkTargetFromLookTarget.create(1f, 3), 1), Pair.of(new DoNothing(30, 60), 1)));
    }
    static Brain<WildPrey> make(WildPrey animal, Brain.Packed data)
    {
        Brain<WildPrey> brain = PROVIDER.makeBrain(animal, data);
        brain.setCoreActivities(Set.of(Activity.CORE)); brain.setDefaultActivity(Activity.IDLE); brain.useDefaultActivity();
        return brain;
    }
    static void tick(WildPrey animal, ServerLevel level)
    {
        animal.getBrain().tick(level, animal);
        animal.getBrain().setActiveActivityToFirstValid(animal.ramming() ? List.of(Activity.AVOID, Activity.RAM, Activity.IDLE) : List.of(Activity.AVOID, Activity.IDLE));
    }
    static void hurt(WildPrey animal, LivingEntity attacker)
    {
        if (animal.ramming()) return;
        Brain<WildPrey> brain = animal.getBrain();
        brain.getMemory(MemoryModuleType.AVOID_TARGET).ifPresent(current -> {
            if (current.getType() != attacker.getType())
            {
                setAvoid(animal, attacker);
                brain.getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES).ifPresent(visible -> visible.findAll(e -> e.getType() == animal.getType()).forEach(e -> {
                    if (e instanceof WildPrey friend)
                    {
                        LivingEntity nearest = friend.getBrain().getMemory(MemoryModuleType.AVOID_TARGET)
                            .filter(old -> old.distanceToSqr(friend) <= attacker.distanceToSqr(friend)).orElse(attacker);
                        setAvoid(friend, nearest);
                    }
                }));
            }
        });
    }
    private static void setAvoid(WildPrey animal, LivingEntity target)
    {
        var brain = animal.getBrain(); brain.eraseMemory(MemoryModuleType.WALK_TARGET); brain.eraseMemory(MemoryModuleType.LOOK_TARGET);
        brain.setMemoryWithExpiry(MemoryModuleType.AVOID_TARGET, target, 140 + animal.getRandom().nextInt(301));
    }
    private static boolean avoids(WildPrey animal, LivingEntity other)
    {
        if (other instanceof Player player) return !animal.ramming() && !player.isCreative() && !player.isSpectator();
        return other.getType().builtInRegistryHolder().is(PREDATORS) || (!animal.ramming() && other.getType().builtInRegistryHolder().is(RAMMERS));
    }
    private static boolean ramTarget(ServerLevel level, WildPrey animal, LivingEntity target)
    {
        if (target == animal || target.getType().builtInRegistryHolder().is(EXEMPT) || !level.getWorldBorder().isWithinBounds(target.getBoundingBox()) || !COMBAT.test(level, animal, target)) return false;
        boolean otherRam = target instanceof WildPrey other && other.ramming();
        if (!otherRam) return true;
        if (!animal.male() || animal.isBaby()) return false;
        boolean male = ((WildPrey) target).male();
        return male && !target.isBaby() && target.getHealth() / target.getMaxHealth() >= .7f;
    }
    private static int cooldown(WildPrey animal) { return animal.male() ? 600 + animal.getRandom().nextInt(401) : 1000 + animal.getRandom().nextInt(601); }
    private static final class FindThreat extends Behavior<WildPrey>
    {
        FindThreat() { super(Map.of(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES, MemoryStatus.VALUE_PRESENT, MemoryModuleType.AVOID_TARGET, MemoryStatus.VALUE_ABSENT)); }
        @Override protected void start(ServerLevel level, WildPrey animal, long time)
        { animal.getBrain().getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES).flatMap(v -> v.findClosest(other -> avoids(animal, other))).ifPresent(other -> animal.getBrain().setMemory(MemoryModuleType.AVOID_TARGET, other)); }
    }
    private static final class Prepare extends Behavior<WildPrey>
    {
        private LivingEntity target;
        private BlockPos start, targetPos;
        private long reached = -1;
        Prepare() { super(Map.of(MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED, MemoryModuleType.RAM_COOLDOWN_TICKS, MemoryStatus.VALUE_ABSENT,
            MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES, MemoryStatus.VALUE_PRESENT, MemoryModuleType.RAM_TARGET, MemoryStatus.VALUE_ABSENT), 160); }
        @Override protected void start(ServerLevel level, WildPrey animal, long time)
        {
            target = animal.getBrain().getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES).flatMap(v -> v.findClosest(e -> ramTarget(level, animal, e))).orElse(null);
            if (target != null) choose(animal); reached = -1;
        }
        private void choose(WildPrey animal) { start = animal.blockPosition(); targetPos = target.blockPosition(); }
        @Override protected boolean canStillUse(ServerLevel level, WildPrey animal, long time) { return target != null && target.isAlive(); }
        @Override protected void tick(ServerLevel level, WildPrey animal, long time)
        {
            var brain = animal.getBrain(); brain.setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(start, 1.6f, 0));
            brain.setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(target, true));
            if (!target.blockPosition().equals(targetPos))
            {
                animal.setTelegraph(brain.getMemory(MemoryModuleType.HURT_BY_ENTITY).map(e -> e.distanceToSqr(animal) < 256).orElse(false) ? 1 : 0);
                animal.getNavigation().stop(); choose(animal); reached = -1;
            }
            else if (animal.blockPosition().equals(start))
            {
                if (reached < 0) reached = time;
                animal.setTelegraph((int)Math.min(20, time - reached + 1));
                if (time - reached >= 20)
                {
                    animal.ramDamage = Math.clamp(1.2f * (float)start.distSqr(targetPos) / 9f, .25f, 2f);
                    brain.setMemory(MemoryModuleType.RAM_TARGET, Vec3.atBottomCenterOf(targetPos).add(.5 * Math.signum(targetPos.getX()-start.getX()), 0, .5 * Math.signum(targetPos.getZ()-start.getZ())));
                    animal.playSound(animal.sound("attack"), 1, animal.getVoicePitch()); target = null; reached = -1;
                }
            }
        }
        @Override protected void stop(ServerLevel level, WildPrey animal, long time)
        {
            if (!animal.getBrain().hasMemoryValue(MemoryModuleType.RAM_TARGET)) { animal.setTelegraph(0); animal.getBrain().setMemory(MemoryModuleType.RAM_COOLDOWN_TICKS, 10); }
            target = null; reached = -1;
        }
    }
    private static final class Charge extends Behavior<WildPrey>
    {
        private Vec3 direction;
        Charge() { super(Map.of(MemoryModuleType.RAM_COOLDOWN_TICKS, MemoryStatus.VALUE_ABSENT, MemoryModuleType.RAM_TARGET, MemoryStatus.VALUE_PRESENT), 200); }
        @Override protected void start(ServerLevel level, WildPrey animal, long time)
        {
            Vec3 target = animal.getBrain().getMemory(MemoryModuleType.RAM_TARGET).orElseThrow();
            direction = new Vec3(animal.blockPosition().getX()-target.x, 0, animal.blockPosition().getZ()-target.z).normalize();
            animal.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(target, 3, 0));
        }
        @Override protected boolean canStillUse(ServerLevel level, WildPrey animal, long time) { return animal.getBrain().hasMemoryValue(MemoryModuleType.RAM_TARGET); }
        @Override protected void tick(ServerLevel level, WildPrey animal, long time)
        {
            var hits = level.getEntitiesOfClass(LivingEntity.class, animal.getBoundingBox().inflate(animal.rammingReach()), e -> ramTarget(level, animal, e));
            if (!hits.isEmpty())
            {
                LivingEntity victim = hits.getFirst(); DamageSource source = level.damageSources().noAggroMobAttack(animal);
                victim.hurtServer(level, source, (float)animal.getAttributeValue(Attributes.ATTACK_DAMAGE) * animal.ramDamage);
                int speed = animal.hasEffect(MobEffects.SPEED) ? animal.getEffect(MobEffects.SPEED).getAmplifier()+1 : 0;
                int slow = animal.hasEffect(MobEffects.SLOWNESS) ? animal.getEffect(MobEffects.SLOWNESS).getAmplifier()+1 : 0;
                float force = Math.clamp(animal.getSpeed() * 1.65f, .2f, 3f) + .25f * (speed-slow);
                float blocked = isBlocked(victim, level.damageSources().mobAttack(animal)) ? .5f : 1f;
                victim.knockback(force * blocked * animal.ramDamage * .6f * (animal.isBaby() ? 1 : 2.5), direction.x, direction.z, source, 1f);
                level.broadcastEntityEvent(animal, (byte)4);
                animal.playSound(animal.soundId("entity.ramming.impact"), 1, 1); finish(animal);
            }
            else if (animal.getBrain().getMemory(MemoryModuleType.WALK_TARGET).isEmpty() || animal.getBrain().getMemory(MemoryModuleType.RAM_TARGET).isEmpty()
                || animal.position().closerThan(animal.getBrain().getMemory(MemoryModuleType.RAM_TARGET).orElseThrow(), .25)) finish(animal);
        }
        private boolean isBlocked(LivingEntity victim, DamageSource source)
        {
            var stack = victim.getItemBlockingWith();
            if (stack == null) return false;
            var block = stack.get(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS);
            if (block == null || block.bypassedBy().map(types -> types.contains(source.typeHolder())).orElse(false)) return false;
            Vec3 origin = source.getSourcePosition();
            double angle = Math.PI;
            if (origin != null)
            {
                Vec3 difference = origin.subtract(victim.position());
                Vec3 toward = new Vec3(difference.x, 0, difference.z).normalize();
                angle = Math.acos(toward.dot(Vec3.directionFromRotation(0, victim.getYHeadRot())));
            }
            return block.resolveBlockedDamage(source, 1f, angle).isPresent();
        }
        private void finish(WildPrey animal)
        { animal.setTelegraph(0); animal.getBrain().setMemory(MemoryModuleType.RAM_COOLDOWN_TICKS, cooldown(animal)); animal.getBrain().eraseMemory(MemoryModuleType.RAM_TARGET); }
        @Override protected void stop(ServerLevel level, WildPrey animal, long time) { if (animal.getBrain().hasMemoryValue(MemoryModuleType.RAM_TARGET)) finish(animal); }
    }
}

/* Adapted from TFC TamableAi, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Set;
import java.util.Optional;
import com.google.common.collect.ImmutableList;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.ai.ActivityData;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.*;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.sensing.SensorType;
import net.minecraft.world.entity.schedule.Activity;

/** Source core, following, hunting and at-home activities on the 26.4 Brain API. */
final class PetBrain
{
    static Activity FOLLOW, HUNT, HOME, SIT;
    static MemoryModuleType<Long> SIT_TIME;
    static MemoryModuleType<net.minecraft.core.GlobalPos> SLEEP_POS;
    static void register()
    {
        FOLLOW=Registry.register(BuiltInRegistries.ACTIVITY,LFC.id("follow"),new Activity("tfc:follow"));
        HUNT=Registry.register(BuiltInRegistries.ACTIVITY,LFC.id("hunt"),new Activity("tfc:hunt"));
        HOME=Registry.register(BuiltInRegistries.ACTIVITY,LFC.id("idle_at_home"),new Activity("tfc:idle_at_home"));
        SIT=Registry.register(BuiltInRegistries.ACTIVITY,LFC.id("sit"),new Activity("tfc:sit"));
        SLEEP_POS=Registry.register(BuiltInRegistries.MEMORY_MODULE_TYPE,LFC.id("sleep_pos"),new MemoryModuleType<>(Optional.of(net.minecraft.core.GlobalPos.CODEC)));
        SIT_TIME=Registry.register(BuiltInRegistries.MEMORY_MODULE_TYPE,LFC.id("sit_time"),new MemoryModuleType<>(Optional.of(Codec.LONG)));
    }
    private static final List<MemoryModuleType<?>> MEMORIES=List.of(MemoryModuleType.LOOK_TARGET,MemoryModuleType.NEAREST_LIVING_ENTITIES,MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES,MemoryModuleType.WALK_TARGET,
        MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE,MemoryModuleType.PATH,MemoryModuleType.LAST_SLEPT,MemoryModuleType.BREED_TARGET,
        MemoryModuleType.TEMPTING_PLAYER,MemoryModuleType.NEAREST_VISIBLE_ADULT,MemoryModuleType.TEMPTATION_COOLDOWN_TICKS,
        MemoryModuleType.AVOID_TARGET,MemoryModuleType.HURT_BY_ENTITY,MemoryModuleType.HURT_BY,MemoryModuleType.HOME,
        MemoryModuleType.ATTACK_TARGET,MemoryModuleType.ATTACK_COOLING_DOWN,MemoryModuleType.IS_PANICKING);
    static Brain<PetAnimal> make(PetAnimal animal, Brain.Packed packed)
    {
        var memories = new java.util.ArrayList<>(MEMORIES); memories.add(SIT_TIME); memories.add(SLEEP_POS);
        Brain.Provider<PetAnimal> provider=Brain.provider(memories,ImmutableList.of(SensorType.NEAREST_LIVING_ENTITIES,SensorType.NEAREST_PLAYERS,
            SensorType.NEAREST_ITEMS,SensorType.NEAREST_ADULT,SensorType.HURT_BY,SensorType.FOOD_TEMPTATIONS),pet -> activities());
        Brain<PetAnimal> brain=provider.makeBrain(animal,packed); brain.setCoreActivities(Set.of(Activity.CORE)); brain.setDefaultActivity(Activity.IDLE); brain.useDefaultActivity(); return brain;
    }
    private static List<ActivityData<PetAnimal>> activities()
    {
        return List.of(
            ActivityData.create(Activity.CORE,0,ImmutableList.of(new Swim<PetAnimal>(.8f),new LookAtTargetSink(45,90),new MoveIfAwake(),new CountDownCooldownTicks(MemoryModuleType.TEMPTATION_COOLDOWN_TICKS))),
            LivestockBrain.<PetAnimal>idle(), LivestockBrain.<PetAnimal>avoid(),
            ActivityData.create(HOME,ImmutableList.of(Pair.of(0,LivestockBrain.watchPlayers()),Pair.of(1,new LivestockBrain.Breed(.5f)),Pair.of(1,new AnimalPanic<PetAnimal>(1f)),
                Pair.of(2,LivestockBrain.tempt()),Pair.of(3,LivestockBrain.followAdult()),Pair.of(3,returnHome()),Pair.of(3,StartAttacking.<PetAnimal>create((level,pet)->pet.unwantedTarget())),
                Pair.of(4,new RunOne<PetAnimal>(ImmutableList.of(Pair.of(StrollToPoi.create(MemoryModuleType.HOME,.6f,10,26),1),Pair.of(StrollAroundPoi.create(MemoryModuleType.HOME,.6f,36),1),
                    Pair.of(SetWalkTargetFromLookTarget.create(1f,3),1),Pair.of(new DoNothing(30,60),1)))))),
            ActivityData.create(FOLLOW,ImmutableList.of(Pair.of(0,followOwner()),Pair.of(1,LivestockBrain.watchPlayers()))),
            ActivityData.create(HUNT,ImmutableList.of(Pair.of(0,followOwner()),Pair.of(1,StartAttacking.<PetAnimal>create((level,pet)->pet.attackTarget())),Pair.of(4,LivestockBrain.watchPlayers()))),
            ActivityData.create(Activity.FIGHT,10,ImmutableList.of(SetWalkTargetFromAttackTargetIfTargetOutOfReach.create(1.15f),MeleeAttack.<PetAnimal>create(40),
                StopAttackingIfTargetInvalid.<PetAnimal>create((level,target)->false,(level,pet,target)->pet.refresh(),false)),MemoryModuleType.ATTACK_TARGET),
            ActivityData.create(SIT,1,ImmutableList.of(SetEntityLookTargetSometimes.create(8f,UniformInt.of(30,60)),SetEntityLookTargetSometimes.create(net.minecraft.world.entity.EntityTypes.PLAYER,8f,UniformInt.of(30,60)),new DoNothing(30,60))),
            ActivityData.create(Activity.REST,10,ImmutableList.of(findSleepPos(),new SleepAtPosition()))
        );
    }
    private static boolean far(PetAnimal pet,int distance)
    { return pet.getBrain().getMemory(MemoryModuleType.HOME).map(home->home.dimension()!=pet.level().dimension()||home.pos().distSqr(pet.blockPosition())>distance*distance).orElse(true); }
    private static boolean wake(PetAnimal pet,MemoryModuleType<Long> since,long now)
    { return pet.getBrain().hasMemoryValue(MemoryModuleType.HURT_BY_ENTITY)||pet.getBrain().getMemory(since).filter(time->now>time+2000).isPresent(); }
    /** Chooses what a pet does next: run from danger, fight, or go back to what it was told. */
    static void update(PetAnimal pet,net.minecraft.server.level.ServerLevel level,boolean more)
    {
        final Brain<PetAnimal> brain=pet.getBrain(); final Activity current=brain.getActiveNonCoreActivity().orElse(null);
        if(current==null)return;
        if(pet.frightened() && !brain.hasMemoryValue(MemoryModuleType.AVOID_TARGET))
            brain.getMemory(MemoryModuleType.ATTACK_TARGET).or(()->brain.getMemory(MemoryModuleType.HURT_BY_ENTITY)).filter(other->!other.getUUID().equals(pet.ownerId())).ifPresent(pet::startFleeing);
        if(pet.frightened() && brain.hasMemoryValue(MemoryModuleType.AVOID_TARGET)) { brain.setActiveActivityIfPossible(Activity.AVOID);return; }
        if(current==Activity.AVOID) { pet.refresh();return; }
        if(brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) { brain.setActiveActivityIfPossible(Activity.FIGHT);return; }
        if(!more)return;
        final long now=CalendarSystem.playerTicks(level); final boolean lost=far(pet,120);
        pet.flags(8,pet.sitting() && brain.getMemory(MemoryModuleType.LOOK_TARGET).filter(look->look instanceof EntityTracker tracker && tracker.getEntity().getUUID().equals(pet.ownerId()) && tracker.isVisibleBy(pet)).isPresent());
        if((current==HUNT||current==FOLLOW) && pet.getOwner()==null)pet.relax(!lost);
        else if(current==HOME)
        {
            if(lost)pet.relax(false);
            else if(!brain.hasMemoryValue(MemoryModuleType.LAST_SLEPT))brain.setMemory(MemoryModuleType.LAST_SLEPT,0L);
            else if(brain.getMemory(MemoryModuleType.LAST_SLEPT).filter(time->now>time+12000).isPresent())brain.setActiveActivityIfPossible(Activity.REST);
        }
        else if(current==SIT && wake(pet,SIT_TIME,now) || current==Activity.REST && pet.sleeping() && wake(pet,MemoryModuleType.LAST_SLEPT,now))pet.relax(!lost);
    }
    private static OneShot<PetAnimal> returnHome()
    {
        return BehaviorBuilder.create(instance -> instance.group(instance.present(MemoryModuleType.HOME),instance.registered(MemoryModuleType.WALK_TARGET)).apply(instance,(home,walk)->(level,pet,time)->{
            var position=instance.get(home);
            if(position.dimension()!=level.dimension() || position.pos().distSqr(pet.blockPosition())<=36*36)return false;
            walk.set(new WalkTarget(position.pos(),1f,10));return true;
        }));
    }
    private static OneShot<PetAnimal> followOwner()
    {
        return BehaviorBuilder.triggerIf(pet -> pet.getOwner()!=null,BehaviorBuilder.create(instance -> instance.group(
            instance.absent(MemoryModuleType.WALK_TARGET),instance.absent(MemoryModuleType.ATTACK_TARGET)).apply(instance,(walk,attack)->(level,pet,time)->{
                if(pet.getOwner()==null)return false; walk.set(new WalkTarget(new EntityTracker(pet.getOwner(),false),1.1f,5)); return true;
            })));
    }
    private static OneShot<PetAnimal> findSleepPos()
    {
        return BehaviorBuilder.create(instance -> instance.group(instance.present(MemoryModuleType.HOME),instance.absent(MemoryModuleType.AVOID_TARGET),
            instance.registered(MemoryModuleType.WALK_TARGET),instance.registered(SLEEP_POS)).apply(instance,(home,avoid,walk,sleep)->(level,pet,time)->{
                var target=instance.tryGet(sleep).orElse(net.minecraft.core.GlobalPos.of(level.dimension(),pet.blockPosition()));
                var tag=net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,LFC.id("pet_sits_on"));
                if(target.dimension()!=level.dimension() || !(level.getBlockState(target.pos()).is(tag)&&level.getBlockState(target.pos().above()).isAir()))
                {
                    var pos=net.minecraft.world.entity.ai.util.LandRandomPos.getPos(pet,12,5,p -> level.getBlockState(p).is(tag)&&level.getBlockState(p.above()).isAir()?pet.getWalkTargetValue(p):-10d);
                    if(pos!=null){sleep.set(net.minecraft.core.GlobalPos.of(level.dimension(),net.minecraft.core.BlockPos.containing(pos)));return true;}
                }
                if(level.getBlockState(target.pos()).getFluidState().isEmpty()){sleep.set(target);return true;}
                return false;
            }));
    }
    private static final class SleepAtPosition extends Behavior<PetAnimal>
    {
        private net.minecraft.core.BlockPos target;private int remaining;
        SleepAtPosition(){super(java.util.Map.of(SLEEP_POS,net.minecraft.world.entity.ai.memory.MemoryStatus.VALUE_PRESENT));}
        @Override protected boolean checkExtraStartConditions(net.minecraft.server.level.ServerLevel level,PetAnimal pet){return !pet.isPassenger()&&!pet.sleeping()&&!pet.isInWater();}
        @Override protected void start(net.minecraft.server.level.ServerLevel level,PetAnimal pet,long time)
        {
            pet.getBrain().getMemory(SLEEP_POS).filter(p -> p.dimension()==level.dimension()).ifPresent(p->{target=p.pos();remaining=100;BehaviorUtils.setWalkAndLookTargetMemories(pet,target,1f,1);});
        }
        @Override protected boolean canStillUse(net.minecraft.server.level.ServerLevel level,PetAnimal pet,long time){return target!=null && checkExtraStartConditions(level,pet) && remaining>0;}
        @Override protected boolean timedOut(long time){return false;}
        @Override protected void tick(net.minecraft.server.level.ServerLevel level,PetAnimal pet,long time)
        {
            if(target.equals(pet.blockPosition())||target.above().equals(pet.blockPosition()))
            {
                pet.flags(1,true);pet.getBrain().setMemory(MemoryModuleType.LAST_SLEPT,CalendarSystem.playerTicks(level));
                pet.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);pet.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);target=null;
            }
            else --remaining;
        }
        @Override protected void stop(net.minecraft.server.level.ServerLevel level,PetAnimal pet,long time){target=null;remaining=0;}
    }
    private static final class MoveIfAwake extends MoveToTargetSink
    { @Override protected boolean checkExtraStartConditions(net.minecraft.server.level.ServerLevel level,net.minecraft.world.entity.Mob mob) { return super.checkExtraStartConditions(level,mob) && (!(mob instanceof PetAnimal pet) || !pet.sitting()&&!pet.sleeping()); } }
    private PetBrain() {}
}

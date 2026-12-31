/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.Comparator;
import java.util.EnumSet;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.AmphibiousNodeEvaluator;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/** Wild amphibious penguin, with original fish hunting and saved sex/age. */
final class MarinePenguin extends AgeableMob
{
    static EntityType<MarinePenguin> TYPE;
    private static final EntityDataAccessor<Boolean> MALE=SynchedEntityData.defineId(MarinePenguin.class,EntityDataSerializers.BOOLEAN);
    private static final TagKey<Item> FOOD=TagKey.create(Registries.ITEM,LFC.id("penguin_food"));
    private static final TagKey<EntityType<?>> SMALL_FISH=TagKey.create(Registries.ENTITY_TYPE,LFC.id("small_fish"));
    private String spawnType;
    private int huntedTicks;
    static void register()
    {
        var key=ResourceKey.<EntityType<?>>create(Registries.ENTITY_TYPE,LFC.id("penguin"));
        TYPE=Registry.register(BuiltInRegistries.ENTITY_TYPE,key,EntityType.Builder.of(MarinePenguin::new,MobCategory.CREATURE).sized(.3f,.6f).clientTrackingRange(10).build(key));
        FabricDefaultAttributeRegistry.register(TYPE,Mob.createMobAttributes().add(Attributes.MAX_HEALTH,8).add(Attributes.MOVEMENT_SPEED,1).add(Attributes.ATTACK_DAMAGE,2).add(Attributes.TEMPT_RANGE,10).add(Attributes.STEP_HEIGHT,1));
        LFC.item("spawn_egg/penguin",p->new SpawnEggItem(p.spawns(TYPE)));
    }
    MarinePenguin(EntityType<? extends MarinePenguin> type,Level level)
    {
        super(type,level);setPathfindingMalus(PathType.WALKABLE,0);setPathfindingMalus(PathType.WATER,0);
        moveControl=new AmphibiousMove(this);lookControl=new SmoothSwimmingLookControl(this,20);
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b){super.defineSynchedData(b);b.define(MALE,true);}
    boolean male(){return entityData.get(MALE);}
    @Override public boolean canAgeUp(){return false;}
    @Override public float getAgeScale(){return isBaby() ? .7f : 1f;}
    @Override public boolean removeWhenFarAway(double distance){return false;}
    @Override public boolean canBreatheUnderwater(){return true;}
    @Override public boolean canBeLeashed(){return getType().builtInRegistryHolder().is(TagKey.create(Registries.ENTITY_TYPE,LFC.id("leashable_wild_animals")));}
    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level,DifficultyInstance difficulty,EntitySpawnReason reason,SpawnGroupData data)
    {var result=super.finalizeSpawn(level,difficulty,reason,data);entityData.set(MALE,random.nextBoolean());setBaby(random.nextFloat()<.1f);return result;}
    @Override public AgeableMob getBreedOffspring(ServerLevel level,AgeableMob mate){return TYPE.create(level,EntitySpawnReason.BREEDING);}
    @Override protected void addAdditionalSaveData(ValueOutput out)
    {super.addAdditionalSaveData(out);out.putBoolean("male",male());out.putBoolean("baby",isBaby());if(spawnType!=null)out.putString("neoforge:spawn_type",spawnType);out.putInt("lfc_hunted_ticks",huntedTicks);}
    @Override protected void readAdditionalSaveData(ValueInput in)
    {super.readAdditionalSaveData(in);entityData.set(MALE,in.getBooleanOr("male",true));setBaby(in.getBooleanOr("baby",isBaby()));spawnType=in.getString("neoforge:spawn_type").orElse(null);huntedTicks=in.getIntOr("lfc_hunted_ticks",0);}
    @Override public void tick()
    {super.tick();if(level() instanceof ServerLevel){if(huntedTicks>0)--huntedTicks;if(isBaby()&&level().getGameTime()%4000==0&&random.nextInt(2000)==0)setBaby(false);}}
    @Override protected void registerGoals()
    {
        goalSelector.addGoal(1,new TemptGoal(this,.5,stack->stack.is(FOOD),false));
        goalSelector.addGoal(2,new FollowAdult());
        goalSelector.addGoal(3,new MeleeAttackGoal(this,.6,true));
        goalSelector.addGoal(4,new RandomSwimmingGoal(this,.5,40));
        goalSelector.addGoal(5,new RandomStrollGoal(this,.15,60));
        goalSelector.addGoal(6,new LookAtPlayerGoal(this,Player.class,6));
        goalSelector.addGoal(7,new RandomLookAroundGoal(this));
        targetSelector.addGoal(1,new NearestAttackableTargetGoal<>(this,LivingEntity.class,30,true,false,(fish,server)->huntedTicks<=0 && fish.getType().builtInRegistryHolder().is(SMALL_FISH)));
    }
    @Override public boolean doHurtTarget(ServerLevel level,Entity target)
    {boolean result=super.doHurtTarget(level,target);if(result&&!target.isAlive())huntedTicks=1000;return result;}
    @Override protected InteractionResult mobInteract(Player player,InteractionHand hand)
    {
        ItemStack held=player.getItemInHand(hand);
        if(held.is(FOOD)&&getHealth()<getMaxHealth()&&level() instanceof ServerLevel server&&!Survival.isRotten(server,held))
        {heal(1);if(!player.hasInfiniteMaterials())held.shrink(1);return InteractionResult.SUCCESS;}
        return super.mobInteract(player,hand);
    }
    @Override protected PathNavigation createNavigation(Level level){return new AmphibiousNavigation(this,level);}
    @Override public void travel(Vec3 input)
    {
        if(isEffectiveAi()&&isInWater()){moveRelative(getSpeed(),input);move(MoverType.SELF,getDeltaMovement());setDeltaMovement(getDeltaMovement().scale(.9));}
        else super.travel(input);
    }
    private SoundEvent sound(String event){return BuiltInRegistries.SOUND_EVENT.getValue(LFC.id("entity.penguin."+event));}
    @Override protected SoundEvent getAmbientSound(){return sound("ambient");}
    @Override protected SoundEvent getHurtSound(DamageSource damage){return sound("hurt");}
    @Override protected SoundEvent getDeathSound(){return sound("death");}
    @Override protected void playStepSound(BlockPos pos,BlockState state){playSound(sound("step"),.15f,1);}
    @Override public void playAmbientSound(){if(!isInWater())super.playAmbientSound();}
    static final class AmphibiousMove extends SmoothSwimmingMoveControl<MarinePenguin>
    {
        private final MoveControl<MarinePenguin> walking;
        AmphibiousMove(MarinePenguin mob){super(mob,85,10,.1f,.5f,false);walking=new MoveControl<>(mob);}
        @Override public void setWantedPosition(double x,double y,double z,double speed){super.setWantedPosition(x,y,z,speed);walking.setWantedPosition(x,y,z,speed);}
        @Override public void strafe(float forward,float side){super.strafe(forward,side);walking.strafe(forward,side);}
        @Override public void tick(){if(mob.isInWater())super.tick();else walking.tick();}
    }
    static final class AmphibiousNavigation extends WaterBoundPathNavigation
    {
        AmphibiousNavigation(Mob mob,Level level){super(mob,level);}
        @Override protected PathFinder createPathFinder(int distance){nodeEvaluator=new AmphibiousNodeEvaluator(false);return new PathFinder(nodeEvaluator,distance);}
        @Override protected boolean canUpdatePath(){return true;}
        @Override public boolean isStableDestination(BlockPos pos){return !level.getBlockState(pos.below()).isAir();}
    }
    private final class FollowAdult extends Goal
    {
        private MarinePenguin adult;private int nextPath;
        FollowAdult(){setFlags(EnumSet.of(Flag.MOVE));}
        @Override public boolean canUse()
        {if(!isBaby())return false;adult=level().getEntitiesOfClass(MarinePenguin.class,getBoundingBox().inflate(30),p->!p.isBaby()).stream().min(Comparator.comparingDouble(MarinePenguin.this::distanceToSqr)).orElse(null);return adult!=null&&distanceToSqr(adult)>225;}
        @Override public boolean canContinueToUse(){return isBaby()&&adult!=null&&adult.isAlive()&&distanceToSqr(adult)>25&&distanceToSqr(adult)<900;}
        @Override public void tick(){if(--nextPath<=0){nextPath=10;getNavigation().moveTo(adult,isInWater()?.6:.17);}}
        @Override public void stop(){adult=null;getNavigation().stop();}
    }
}

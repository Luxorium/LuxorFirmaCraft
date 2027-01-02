/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.animal.fish.WaterAnimal;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.BreathAirGoal;
import net.minecraft.world.entity.ai.goal.DolphinJumpGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.LevelReader;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.entity.animal.squid.GlowSquid;
import net.minecraft.world.entity.animal.dolphin.Dolphin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Squid and dolphins use their original TFC IDs, sizes, spawn eggs and loot. */
final class MarineAnimals
{
    static final Map<String,EntityType<? extends Mob>> TYPES=new LinkedHashMap<>();
    static void register()
    {
        MarinePenguin.register();
        var squid=register("squid",EntityType.Builder.of(InkSquid::new,MobCategory.WATER_CREATURE).sized(.8f,.8f).eyeHeight(.4f).clientTrackingRange(8));
        var glow=register("octopoteuthis",EntityType.Builder.of(GlowInkSquid::new,MobCategory.UNDERGROUND_WATER_CREATURE).sized(.8f,.8f).eyeHeight(.4f).clientTrackingRange(8));
        var manatee=register("manatee",EntityType.Builder.of(Manatee::new,MobCategory.WATER_CREATURE).sized(1.5f,1.2f).eyeHeight(.3f));
        var orca=register("orca",EntityType.Builder.of(MarineDolphin::new,MobCategory.WATER_CREATURE).sized(1.1f,1f).eyeHeight(.3f));
        var dolphin=register("dolphin",EntityType.Builder.of(MarineDolphin::new,MobCategory.WATER_CREATURE).sized(.9f,.6f).eyeHeight(.3f));
        FabricDefaultAttributeRegistry.register(squid,Squid.createAttributes());
        FabricDefaultAttributeRegistry.register(glow,GlowSquid.createAttributes());
        FabricDefaultAttributeRegistry.register(dolphin,Dolphin.createAttributes());
        FabricDefaultAttributeRegistry.register(orca,Dolphin.createAttributes());
        FabricDefaultAttributeRegistry.register(manatee,AbstractFish.createAttributes().add(Attributes.MOVEMENT_SPEED,.4).add(Attributes.MAX_HEALTH,20));
    }
    private static <T extends Mob> EntityType<T> register(String name,EntityType.Builder<T> builder)
    {
        ResourceKey<EntityType<?>> key=ResourceKey.create(Registries.ENTITY_TYPE,LFC.id(name));
        EntityType<T> type=Registry.register(BuiltInRegistries.ENTITY_TYPE,key,builder.build(key));
        TYPES.put(name,type);LFC.item("spawn_egg/"+name,p->new SpawnEggItem(p.spawns(type)));return type;
    }
    static boolean acceptsWater(String name,FluidState fluid)
    {
        boolean salt=fluid.getType()==RiverWater.SALT || fluid.getType()==RiverWater.FLOWING_SALT;
        return (name.equals("dolphin") || name.equals("orca")) ? salt : name.equals("manatee") ? fluid.getType()==Fluids.WATER : salt || fluid.getType()==Fluids.WATER || fluid.getType()==RiverWater.RIVER;
    }
    static void size(Squid squid,int max)
    {
        int size=22+squid.getRandom().nextInt(max-21);
        applySize(squid,size);
    }
    static void applySize(Squid squid,int size)
    {
        squid.getAttribute(Attributes.MAX_HEALTH).setBaseValue(size);
        squid.getAttribute(Attributes.SCALE).setBaseValue(size/128f*5f);
        squid.setHealth(squid.getMaxHealth());squid.refreshDimensions();
    }
    static void fit(Squid squid,ServerLevelAccessor level,EntitySpawnReason reason)
    {
        if(reason!=EntitySpawnReason.NATURAL && reason!=EntitySpawnReason.CHUNK_GENERATION)return;
        while(level.collidesWithSuffocatingBlock(squid,squid.getBoundingBox()))
        {
            int size=(int)(squid.getAttributeValue(Attributes.SCALE)*128f/5f*.8f);
            if(size<22){squid.discard();return;}
            applySize(squid,size);
        }
    }
    static void ink(Squid squid,boolean glow)
    {
        if(squid.getLastHurtByMob() instanceof Player player && squid.getRandom().nextInt(3)==0 && player.distanceToSqr(squid)<64)
            player.addEffect(new MobEffectInstance(glow ? InkEffects.GLOW_INK : InkEffects.INK,100));
    }
    static final class InkSquid extends Squid
    {
        private String legacySpawn;
        InkSquid(EntityType<? extends Squid> type,Level level){super(type,level);}
        @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level,DifficultyInstance d,EntitySpawnReason reason,SpawnGroupData data)
        {var result=super.finalizeSpawn(level,d,reason,data);setBaby(false);size(this,65);fit(this,level,reason);return result;}
        @Override public boolean hurtServer(ServerLevel level,DamageSource source,float amount)
        {boolean result=super.hurtServer(level,source,amount);if(result)ink(this,false);return result;}
        @Override protected void readAdditionalSaveData(ValueInput in){super.readAdditionalSaveData(in);legacySpawn=in.getString("neoforge:spawn_type").orElse(null);refreshDimensions();}
        @Override protected void addAdditionalSaveData(ValueOutput out){super.addAdditionalSaveData(out);if(legacySpawn!=null)out.putString("neoforge:spawn_type",legacySpawn);}
    }
    static final class GlowInkSquid extends GlowSquid
    {
        private String legacySpawn;
        private BlockPos lightPos=BlockPos.ZERO;
        GlowInkSquid(EntityType<? extends GlowSquid> type,Level level){super(type,level);}
        @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level,DifficultyInstance d,EntitySpawnReason reason,SpawnGroupData data)
        {var result=super.finalizeSpawn(level,d,reason,data);setBaby(false);size(this,100);fit(this,level,reason);return result;}
        @Override public boolean hurtServer(ServerLevel level,DamageSource source,float amount)
        {boolean result=super.hurtServer(level,source,amount);if(result)ink(this,true);return result;}
        @Override protected void readAdditionalSaveData(ValueInput in)
        {
            super.readAdditionalSaveData(in);legacySpawn=in.getString("neoforge:spawn_type").orElse(null);refreshDimensions();
            lightPos=new BlockPos(in.getIntOr("lightX",0),in.getIntOr("lightY",0),in.getIntOr("lightZ",0));
        }
        @Override protected void addAdditionalSaveData(ValueOutput out)
        {
            super.addAdditionalSaveData(out);if(legacySpawn!=null)out.putString("neoforge:spawn_type",legacySpawn);
            out.putInt("lightX",lightPos.getX());out.putInt("lightY",lightPos.getY());out.putInt("lightZ",lightPos.getZ());
        }
        private void removeLight()
        {
            if(!(level() instanceof ServerLevel server) || lightPos.equals(BlockPos.ZERO) || !server.hasChunkAt(lightPos))return;
            BlockState old=server.getBlockState(lightPos);
            if(old.is(LFC.block("light")))server.setBlockAndUpdate(lightPos,old.getFluidState().createLegacyBlock());
            lightPos=BlockPos.ZERO;
        }
        @Override public void tick()
        {
            super.tick();
            if(!(level() instanceof ServerLevel server) || tickCount%20!=0)return;
            BlockPos current=blockPosition();
            if(!lightPos.equals(BlockPos.ZERO) && lightPos.distSqr(current)<=9 && server.hasChunkAt(lightPos) && server.getBlockState(lightPos).is(LFC.block("light")))return;
            removeLight();
            if(!server.hasChunkAt(current))return;
            BlockState state=server.getBlockState(current);FluidState fluid=state.getFluidState();
            if(!state.isAir() && (!(state.getBlock() instanceof LiquidBlock) || !fluid.isSource()))return;
            WoodWater.Content content=WoodWater.of(fluid);
            if(!fluid.isEmpty() && content==WoodWater.Content.EMPTY)return;
            int size=(int)Math.ceil(getAttributeValue(Attributes.SCALE)*128f/5f);
            int light=Math.clamp((int)(size*.234375f),1,15);
            BlockState replacement=LFC.block("light").defaultBlockState().setValue(GlowLight.LEVEL,light).setValue(WoodWater.FLUID,content);
            if(server.setBlockAndUpdate(current,replacement))lightPos=current.immutable();
        }
        @Override public void remove(net.minecraft.world.entity.Entity.RemovalReason reason){removeLight();super.remove(reason);}
        @Override public net.minecraft.world.entity.Entity teleport(TeleportTransition transition){removeLight();return super.teleport(transition);}
    }
    static final class MarineDolphin extends Dolphin
    {
        private String legacySpawn;
        final AnimationState attacking=new AnimationState();
        MarineDolphin(EntityType<? extends Dolphin> type,Level level){super(type,level);}
        @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level,DifficultyInstance difficulty,EntitySpawnReason reason,SpawnGroupData data)
        {var result=super.finalizeSpawn(level,difficulty,reason,data);setBaby(false);return result;}
        @Override public boolean doHurtTarget(ServerLevel server,net.minecraft.world.entity.Entity target)
        {boolean hit=super.doHurtTarget(server,target);level().broadcastEntityEvent(this,(byte)4);return hit;}
        @Override public void handleEntityEvent(byte event)
        {if(event==4)attacking.start(tickCount);super.handleEntityEvent(event);}
        @Override protected void registerGoals()
        {
            goalSelector.addGoal(0,new BreathAirGoal(this));
            goalSelector.addGoal(0,new FindWater(this));
            goalSelector.addGoal(1,new FishingHookGoal(this));
            goalSelector.addGoal(3,new MeleeAttackGoal(this,1.2,true));
            goalSelector.addGoal(4,new RandomSwimmingGoal(this,1,10));
            goalSelector.addGoal(4,new RandomLookAroundGoal(this));
            goalSelector.addGoal(5,new LookAtPlayerGoal(this,Player.class,6));
            goalSelector.addGoal(5,new DolphinJumpGoal(this,10));
            goalSelector.addGoal(8,new FollowBoat());
            var hunted=TagKey.create(Registries.ENTITY_TYPE,LFC.id("hunted_by_ocean_predators"));
            targetSelector.addGoal(1,new NearestAttackableTargetGoal<>(this,LivingEntity.class,1000,true,false,(prey,server)->prey.getType().builtInRegistryHolder().is(hunted)));
        }
        @Override protected void readAdditionalSaveData(ValueInput in){super.readAdditionalSaveData(in);legacySpawn=in.getString("neoforge:spawn_type").orElse(null);}
        @Override protected void addAdditionalSaveData(ValueOutput out){super.addAdditionalSaveData(out);if(legacySpawn!=null)out.putString("neoforge:spawn_type",legacySpawn);}
        @Override protected float getBlockSpeedFactor()
        {return level().getBlockState(blockPosition()).is(TagKey.create(Registries.BLOCK,LFC.id("animal_ignored_plants")))?1f:super.getBlockSpeedFactor();}
        private final class FollowBoat extends Goal
        {
            private AbstractBoat boat;private int pathDelay;
            FollowBoat(){setFlags(EnumSet.of(Flag.MOVE));}
            @Override public boolean canUse()
            {
                boat=level().getEntitiesOfClass(AbstractBoat.class,getBoundingBox().inflate(5),b->b.getControllingPassenger() instanceof Player && b.getDeltaMovement().horizontalDistanceSqr()>1e-4).stream().findFirst().orElse(null);
                return boat!=null;
            }
            @Override public boolean canContinueToUse(){return boat!=null&&boat.isAlive()&&boat.getControllingPassenger() instanceof Player&&distanceToSqr(boat)<256;}
            @Override public void tick()
            {
                if(--pathDelay>0)return;pathDelay=10;
                var movement=boat.getDeltaMovement();var behind=movement.horizontalDistanceSqr()>1e-5?movement.normalize().scale(-2):net.minecraft.world.phys.Vec3.ZERO;
                getNavigation().moveTo(boat.getX()+behind.x,boat.getY(),boat.getZ()+behind.z,1);
            }
            @Override public void stop(){boat=null;getNavigation().stop();}
        }
    }
    static class FindWater extends MoveToBlockGoal
    {
        FindWater(net.minecraft.world.entity.PathfinderMob mob){super(mob,1,8);}
        @Override public boolean canUse(){return !mob.isInWater()&&super.canUse();}
        @Override public boolean canContinueToUse(){return !mob.isInWater()&&super.canContinueToUse();}
        @Override protected boolean isValidTarget(LevelReader level,BlockPos pos){return level.getFluidState(pos).is(FluidTags.WATER);}
    }
    static final class Manatee extends WaterAnimal
    {
        private static final EntityDataAccessor<Boolean> ALGAE=SynchedEntityData.defineId(Manatee.class,EntityDataSerializers.BOOLEAN);
        private static final long ALGAE_GROWTH_TICKS=20L*24000L;
        private long birth;
        private String legacySpawn;
        final AnimationState swimming=new AnimationState(),idle=new AnimationState();
        Manatee(EntityType<? extends WaterAnimal> type,Level level)
        {super(type,level);moveControl=new SmoothSwimmingMoveControl<>(this,85,10,.1f,.5f,true);lookControl=new SmoothSwimmingLookControl(this,10);}
        @Override protected void defineSynchedData(SynchedEntityData.Builder b){super.defineSynchedData(b);b.define(ALGAE,false);}
        boolean hasAlgae(){return entityData.get(ALGAE);}
        private long time(){return level() instanceof ServerLevel server ? CalendarSystem.playerTicks(server) : 0;}
        @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor l,DifficultyInstance d,EntitySpawnReason r,SpawnGroupData data)
        {birth=time()+(random.nextFloat()<.1f ? ALGAE_GROWTH_TICKS : 0);return super.finalizeSpawn(l,d,r,data);}
        @Override protected void readAdditionalSaveData(ValueInput in)
        {
            super.readAdditionalSaveData(in);
            birth = in.getLongOr("birth", time());
            if (level() instanceof ServerLevel server && in.getLong("birth").isPresent() && !in.getBooleanOr("playerClock", false))
                birth = CalendarSystem.importCalendarTimer(server, birth, -ALGAE_GROWTH_TICKS, ALGAE_GROWTH_TICKS + 1);
            legacySpawn = in.getString("neoforge:spawn_type").orElse(null);
        }
        @Override protected void addAdditionalSaveData(ValueOutput out)
        {super.addAdditionalSaveData(out);out.putLong("birth",birth);out.putBoolean("playerClock",true);if(legacySpawn!=null)out.putString("neoforge:spawn_type",legacySpawn);}
        @Override protected PathNavigation createNavigation(Level l){return new WaterBoundPathNavigation(this,l);}
        @Override protected void registerGoals()
        {super.registerGoals();goalSelector.addGoal(0,new PanicGoal(this,1.2));goalSelector.addGoal(2,WaryGoal.players(this));goalSelector.addGoal(4,new RandomSwimmingGoal(this,1,40));}
        @Override public void tick()
        {
            if(level().isClientSide()) {boolean moving=getDeltaMovement().lengthSqr()>1e-4;swimming.animateWhen(moving,tickCount);idle.animateWhen(!moving,tickCount);}
            else if(tickCount%20==0) entityData.set(ALGAE,time()-birth>ALGAE_GROWTH_TICKS);
            super.tick();
        }
        private SoundEvent sound(String action){return BuiltInRegistries.SOUND_EVENT.getValue(LFC.id("entity.manatee."+action));}
        @Override protected SoundEvent getAmbientSound(){return sound("ambient");}
        @Override protected SoundEvent getDeathSound(){return sound("death");}
        @Override protected SoundEvent getHurtSound(DamageSource source){return sound("hurt");}
        @Override public void playAmbientSound(){if(isInWater())super.playAmbientSound();}
        @Override public float getVoicePitch(){return super.getVoicePitch()*.5f;}
        @Override public void aiStep()
        {
            if(!isInWater() && onGround() && verticalCollision)
            {setDeltaMovement(getDeltaMovement().add((random.nextFloat()*2-1)*.05,.4,(random.nextFloat()*2-1)*.05));setOnGround(false);syncVelocity=true;playSound(sound("flop"),getSoundVolume(),getVoicePitch());}
            super.aiStep();
        }
    }
    private MarineAnimals(){}
}

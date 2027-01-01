/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.schedule.Activity;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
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
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Wild diurnal bears. Their source AI hunts within a home territory and sleeps at night. */
class WildPredators extends AgeableMob
{
    static final String[] NAMES={"polar_bear","grizzly_bear","black_bear","cougar","panther","lion","sabertooth","tiger"};
    static final Map<String,EntityType<WildPredators>> TYPES=new LinkedHashMap<>();
    private static final EntityDataAccessor<Boolean> MALE=SynchedEntityData.defineId(WildPredators.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> CLIMBING=SynchedEntityData.defineId(WildPredators.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> SLEEPING=SynchedEntityData.defineId(WildPredators.class,EntityDataSerializers.BOOLEAN);
    private static final TagKey<EntityType<?>> PREY=TagKey.create(Registries.ENTITY_TYPE,LFC.id("hunted_by_land_predators"));
    final AnimationState sleepingAnimation=new AnimationState(),attackingAnimation=new AnimationState();
    BlockPos home;
    int passiveTicks,huntedTicks;

    @Override protected Brain<WildPredators> makeBrain(Brain.Packed packed) { return TFCBrain.predator(this, packed); }
    @Override @SuppressWarnings("unchecked") public Brain<WildPredators> getBrain() { return (Brain<WildPredators>) super.getBrain(); }
    int wakeTicks() { return getBrain().getMemory(TFCBrain.WAKEUP_TICKS).orElse(0); }
    void wakeFor(int ticks)
    {
        if (ticks > 0) getBrain().setMemory(TFCBrain.WAKEUP_TICKS, ticks);
        else getBrain().eraseMemory(TFCBrain.WAKEUP_TICKS);
    }
    private int stuckTicks;
    private String spawnType;
    static void register()
    {
        for(String name:NAMES)
        {
            var key=ResourceKey.<EntityType<?>>create(Registries.ENTITY_TYPE,LFC.id(name));
            boolean cat=!name.endsWith("_bear");
            float width=cat?(name.equals("tiger")||name.equals("sabertooth")?1.1f:1f):name.equals("black_bear")?1.2f:1.4f;
            float height=cat?(name.equals("tiger")||name.equals("sabertooth")?1.3f:name.equals("lion")?1.2f:1.1f):name.equals("black_bear")?1.3f:name.equals("grizzly_bear")?1.6f:1.4f;
            var builder=EntityType.Builder.of(WildPredators::new,MobCategory.CREATURE).sized(width,height).clientTrackingRange(10);
            if(!cat)builder.immuneTo(TagKey.create(Registries.BLOCK,LFC.id("bear_immune_blocks")));
            var type=Registry.register(BuiltInRegistries.ENTITY_TYPE,key,builder.build(key));
            TYPES.put(name,type);
            FabricDefaultAttributeRegistry.register(type,Mob.createMobAttributes().add(Attributes.MAX_HEALTH,cat?30:40).add(Attributes.MOVEMENT_SPEED,.3f).add(Attributes.ATTACK_KNOCKBACK,1).add(Attributes.ATTACK_DAMAGE,cat?7:6).add(Attributes.KNOCKBACK_RESISTANCE,cat?.25:.8).add(Attributes.STEP_HEIGHT,1));
            LFC.item("spawn_egg/"+name,p->new SpawnEggItem(p.spawns(type)));
        }
    }
    WildPredators(EntityType<? extends WildPredators> type,Level level)
    {
        super(type,level);getNavigation().setCanFloat(true);
        setPathfindingMalus(PathType.POWDER_SNOW,-1);setPathfindingMalus(PathType.ON_TOP_OF_POWDER_SNOW,-1);setPathfindingMalus(PathType.FIRE_IN_NEIGHBOR,16);setPathfindingMalus(PathType.FIRE,-1);
    }
    String species(){return BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath();}
    boolean male(){return entityData.get(MALE);}
    boolean feline(){return !species().endsWith("_bear") && !(this instanceof PackPredator) && !(this instanceof CrocodileAnimal);}
    boolean diurnal(){return species().endsWith("_bear");}
    boolean restHours()
    {
        final var schedule = diurnal() ? TFCBrain.Schedule.DIURNAL : TFCBrain.Schedule.NOCTURNAL;
        return schedule.at(level().getOverworldClockTime()) == Activity.REST;
    }
    @Override protected PathNavigation createNavigation(Level level){return feline()?new WallClimberNavigation(this,level):super.createNavigation(level);}
    @Override public boolean onClimbable(){return feline()&&entityData.get(CLIMBING);}
    @Override protected void defineSynchedData(SynchedEntityData.Builder b){super.defineSynchedData(b);b.define(MALE,true);b.define(SLEEPING,false);b.define(CLIMBING,false);}
    @Override public boolean isSleeping(){return entityData.get(SLEEPING);}
    void sleeping(boolean value){entityData.set(SLEEPING,value);if(value)getNavigation().stop();}
    boolean followsPack(){return false;}
    /** Settles somewhere else after straying out of its territory, or when its den is in water. */
    void findNewHome()
    {
        final double distance=blockPosition().distSqr(home());
        if(distance<=10000 && !(distance<9 && isInWater()))return;
        final var found=net.minecraft.world.entity.ai.util.LandRandomPos.getPos(this,10,5);
        if(found!=null){home=BlockPos.containing(found);getNavigation().moveTo(found.x,found.y,found.z,1);}
    }
    @Override public float getWalkTargetValue(BlockPos pos,net.minecraft.world.level.LevelReader level){return level.getBlockState(pos.below()).is(VanillaWildlife.block("bush_plantable_on"))?10:level.getPathfindingCostFromLightLevels(pos)-.5f;}
    @Override protected void onOffspringSpawnedFromEgg(Player player,Mob offspring){super.onOffspringSpawnedFromEgg(player,offspring);if(offspring instanceof WildPredators cub)cub.home=home();}
    BlockPos home(){if(home==null)home=blockPosition().immutable();return home;}
    @Override public boolean canAgeUp(){return false;}
    @Override public boolean removeWhenFarAway(double distance){return false;}
    @Override public boolean canBeLeashed(){return getType().builtInRegistryHolder().is(TagKey.create(Registries.ENTITY_TYPE,LFC.id("leashable_wild_animals")));}
    @Override public float getAgeScale(){return isBaby()?.7f:1;}
    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level,DifficultyInstance difficulty,EntitySpawnReason reason,SpawnGroupData data)
    {var result=super.finalizeSpawn(level,difficulty,reason,data);entityData.set(MALE,random.nextBoolean());setBaby(random.nextFloat()<.1f);home=blockPosition().immutable();return result;}
    @Override public AgeableMob getBreedOffspring(ServerLevel level,AgeableMob other){return getType().create(level,EntitySpawnReason.BREEDING) instanceof AgeableMob baby ? baby : null;}
    @Override protected void addAdditionalSaveData(ValueOutput out)
    {
        super.addAdditionalSaveData(out);out.putBoolean("male",male());out.putBoolean("baby",isBaby());out.putBoolean("sleeping",isSleeping());
        if(home!=null){out.putInt("lfc_home_x",home.getX());out.putInt("lfc_home_y",home.getY());out.putInt("lfc_home_z",home.getZ());}
        out.putInt("lfc_wake_ticks",wakeTicks());out.putInt("lfc_passive_ticks",passiveTicks);out.putInt("lfc_hunted_ticks",huntedTicks);
        if(spawnType!=null)out.putString("neoforge:spawn_type",spawnType);
    }
    @Override protected void readAdditionalSaveData(ValueInput in)
    {
        super.readAdditionalSaveData(in);entityData.set(MALE,in.getBooleanOr("male",true));setBaby(in.getBooleanOr("baby",isBaby()));sleeping(in.getBooleanOr("sleeping",false));spawnType=in.getString("neoforge:spawn_type").orElse(null);
        if(in.getInt("lfc_home_x").isPresent())home=new BlockPos(in.getIntOr("lfc_home_x",0),in.getIntOr("lfc_home_y",0),in.getIntOr("lfc_home_z",0));
        else home=in.childOrEmpty("Brain").childOrEmpty("memories").childOrEmpty("minecraft:home").read("value",GlobalPos.CODEC).filter(global->global.dimension().equals(level().dimension())).map(GlobalPos::pos).orElse(null);
        wakeFor(in.getIntOr("lfc_wake_ticks",wakeTicks()));passiveTicks=in.getIntOr("lfc_passive_ticks",0);huntedTicks=in.getIntOr("lfc_hunted_ticks",0);
    }
    @Override protected boolean canRide(net.minecraft.world.entity.Entity vehicle) { return !(vehicle instanceof net.minecraft.world.entity.vehicle.boat.AbstractBoat) && super.canRide(vehicle); }
    @Override public void tick()
    {
        super.tick();
        if(level().isClientSide())
        {
            sleepingAnimation.animateWhen(isSleeping(),tickCount);
            if(isSleeping() && getRandom().nextInt(10)==0) level().addParticle(Particles.SLEEP,getX(),getY()+getEyeHeight(),getZ(),.01,.05,.01);
        }
        else if(level() instanceof ServerLevel server)
        {
            if(feline())entityData.set(CLIMBING,horizontalCollision);
            getBrain().tick(server, this);
            if (wakeTicks() > 0) wakeFor(wakeTicks() - 1);
            if(passiveTicks>0)--passiveTicks;if(huntedTicks>0)--huntedTicks;
            if(isBaby()&&level().getGameTime()%4000==0&&random.nextInt(2000)==0)setBaby(false);
            if(getHealth()<5){passiveTicks=Math.max(passiveTicks,200);setTarget(null);}
            if(getTarget()!=null && blockPosition().distSqr(home())>6400)setTarget(null);
            setAggressive(getTarget()!=null);
            if(tickCount%20==0)
            {
                boolean rest=restHours(), disturbed=isInWater() || blockPosition().distSqr(home())>25 || !level().getEntitiesOfClass(LivingEntity.class,getBoundingBox(),e->e!=this&&e.isAlive()&&!e.isSpectator()&&canAttack(e)).isEmpty();
                if(isSleeping() && (!rest || disturbed || getTarget()!=null)) {sleeping(false);if(disturbed)wakeFor(100);}
                if(rest && !isSleeping() && !disturbed && wakeTicks()==0 && getTarget()==null && blockPosition().distSqr(home())<25)sleeping(true);
                if(getTarget()==null && (rest||followsPack()))findNewHome();
                // Give up on something that could not be reached for ten seconds.
                final var path=getNavigation().getPath();
                stuckTicks=getTarget()!=null && path!=null && !path.canReach()?stuckTicks+20:0;
                if(stuckTicks>200){setTarget(null);stuckTicks=0;}
            }
        }
    }
    @Override public boolean hurtServer(ServerLevel server,DamageSource source,float amount)
    {
        boolean hurt=super.hurtServer(server,source,amount);
        if(hurt){sleeping(false);wakeFor(100);passiveTicks=0;huntedTicks=0;
            if(source.getDirectEntity() instanceof LivingEntity attacker && !(attacker instanceof Player p && (p.isCreative()||p.isSpectator())))setTarget(attacker);}
        return hurt;
    }
    @Override public boolean doHurtTarget(ServerLevel server,Entity target)
    {
        boolean hit=super.doHurtTarget(server,target);level().broadcastEntityEvent(this,(byte)4);playSound(sound("attack"),1,getVoicePitch());
        if(hit&&!target.isAlive()){huntedTicks=12000;setTarget(null);}return hit;
    }
    @Override public void handleEntityEvent(byte id){if(id==4){attackingAnimation.start(tickCount);playSound(sound("attack"),1,getVoicePitch());}super.handleEntityEvent(id);}
    @Override protected void registerGoals()
    {
        goalSelector.addGoal(0,new FloatGoal(this)
        {
            /** Swimming predators push towards what they hunt. */
            @Override public void tick()
            {
                if(getRandom().nextFloat()>=.8f)return;
                getJumpControl().jump();
                final LivingEntity target=getTarget();if(target==null)return;
                final var away=target.position().subtract(position());
                if(away.lengthSqr()>9 && target.getY()-3<=getY()){final var push=away.normalize().scale(.25);setDeltaMovement(getDeltaMovement().add(push.x,.1,push.z));}
            }
        });
        goalSelector.addGoal(1,new AvoidEntityGoal<>(this,LivingEntity.class,16,1.2,1.2,e->getHealth()<5 && e==getLastHurtByMob()));
        goalSelector.addGoal(2,new FollowAdult());
        goalSelector.addGoal(3,new BearAttack());
        goalSelector.addGoal(5,new ReturnHome());
        goalSelector.addGoal(6,new WaterAvoidingRandomStrollGoal(this,.4){@Override public boolean canUse(){return !isSleeping()&&super.canUse();}@Override public boolean canContinueToUse(){return !isSleeping()&&super.canContinueToUse();}});
        goalSelector.addGoal(7,new LookAtPlayerGoal(this,Player.class,8){@Override public boolean canUse(){return !isSleeping()&&super.canUse();}});
        goalSelector.addGoal(8,new RandomLookAroundGoal(this){@Override public boolean canUse(){return !isSleeping()&&super.canUse();}});
        targetSelector.addGoal(1,new HurtByTargetGoal(this));
        targetSelector.addGoal(2,new NearestAttackableTargetGoal<>(this,Player.class,10,true,false,(prey,server)->canHunt()));
        targetSelector.addGoal(3,new NearestAttackableTargetGoal<>(this,LivingEntity.class,10,true,false,(prey,server)->canHunt()&&!prey.isInWater()&&prey.getType().builtInRegistryHolder().is(PREY)));
    }
    /** While it should be asleep, a predator only hunts if something woke it. */
    boolean canHunt(){return !isBaby()&&(!restHours()||wakeTicks()>0)&&!isSleeping()&&passiveTicks<=0&&huntedTicks<=0;}
    String soundName(){return feline()?(species().equals("panther")?"cougar":species()):"bear";}
    SoundEvent sound(String event){return BuiltInRegistries.SOUND_EVENT.getValue(LFC.id("entity."+soundName()+"."+event));}
    @Override protected SoundEvent getAmbientSound(){return sound(isSleeping()?"sleep":"ambient");}
    @Override protected SoundEvent getHurtSound(DamageSource damage){return sound("hurt");}
    @Override protected SoundEvent getDeathSound(){return sound("death");}
    @Override protected void playStepSound(BlockPos pos,BlockState state){playSound(sound("step"),.15f,1);}
    final class BearAttack extends MeleeAttackGoal
    {
        BearAttack(){super(WildPredators.this,1.15,true);}
        @Override public boolean canUse(){return !isSleeping()&&getHealth()>=5&&super.canUse();}
        @Override public boolean canContinueToUse(){return !isSleeping()&&getHealth()>=5&&blockPosition().distSqr(home())<=6400&&super.canContinueToUse();}
        @Override protected int getAttackInterval(){return 40;}
    }
    final class ReturnHome extends Goal
    {
        ReturnHome(){setFlags(EnumSet.of(Flag.MOVE));}
        @Override public boolean canUse(){return getTarget()==null&&!isSleeping()&&blockPosition().distSqr(home())>25 && (restHours()||passiveTicks>0);}
        @Override public void start(){getNavigation().moveTo(home().getX()+.5,home().getY(),home().getZ()+.5,1.2);}
        @Override public boolean canContinueToUse(){return !isSleeping()&&getTarget()==null&&!getNavigation().isDone()&&blockPosition().distSqr(home())>25;}
        @Override public void stop(){getNavigation().stop();}
    }
    final class FollowAdult extends Goal
    {
        private WildPredators adult;private int delay;
        FollowAdult(){setFlags(EnumSet.of(Flag.MOVE));}
        @Override public boolean canUse(){if(!isBaby()||isSleeping())return false;adult=level().getEntitiesOfClass(WildPredators.class,getBoundingBox().inflate(16),other->!other.isBaby()&&other.getType()==getType()).stream().min(Comparator.comparingDouble(WildPredators.this::distanceToSqr)).orElse(null);return adult!=null&&distanceToSqr(adult)>25;}
        @Override public boolean canContinueToUse(){return isBaby()&&!isSleeping()&&adult!=null&&adult.isAlive()&&distanceToSqr(adult)>9&&distanceToSqr(adult)<256;}
        @Override public void tick(){if(--delay<=0){delay=10;getNavigation().moveTo(adult,1.25);}}
        @Override public void stop(){adult=null;getNavigation().stop();}
    }
}

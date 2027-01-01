/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.entity.animal.fish.AbstractSchoolingFish;
import net.minecraft.world.entity.animal.fish.Cod;
import net.minecraft.world.entity.animal.fish.Pufferfish;
import net.minecraft.world.entity.animal.fish.TropicalFish;
import net.minecraft.world.entity.animal.fish.WaterAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Saltwater fish, variant jellyfish, and four bottom-dwelling aquatic animals. */
final class AquaticExtras
{
    static final Map<String,EntityType<? extends Mob>> TYPES=new LinkedHashMap<>();
    static final String[] FISH={"cod","tropical_fish","pufferfish","jellyfish"};
    static final String[] CRITTERS={"isopod","lobster","crayfish","horseshoe_crab"};
    private static final TagKey<net.minecraft.world.level.block.Block> IGNORED_PLANTS=TagKey.create(Registries.BLOCK,LFC.id("animal_ignored_plants"));
    private static final TagKey<EntityType<?>> PREDATORS=TagKey.create(Registries.ENTITY_TYPE,LFC.id("ocean_predators"));
    private static SoundEvent jellyAmbient,jellyDeath,jellyHurt,jellyFlop;
    static void register()
    {
        marine("cod",EntityType.Builder.of(MarineCod::new,MobCategory.WATER_AMBIENT).sized(.5f,.3f).eyeHeight(.26f).clientTrackingRange(4));
        marine("tropical_fish",EntityType.Builder.of(MarineTropical::new,MobCategory.WATER_AMBIENT).sized(.5f,.4f).eyeHeight(.26f).clientTrackingRange(4));
        marine("pufferfish",EntityType.Builder.of(MarinePuffer::new,MobCategory.WATER_AMBIENT).sized(.7f,.7f).eyeHeight(.455f).clientTrackingRange(4));
        jellyAmbient=sound("ambient"); jellyDeath=sound("death"); jellyHurt=sound("hurt"); jellyFlop=sound("flop");
        marine("jellyfish",EntityType.Builder.of(Jelly::new,MobCategory.WATER_AMBIENT).sized(.5f,.5f).eyeHeight(.26f).clientTrackingRange(4));
        for(String name:CRITTERS)
        {
            ResourceKey<EntityType<?>> key=ResourceKey.create(Registries.ENTITY_TYPE,LFC.id(name));
            EntityType<Critter> type=Registry.register(BuiltInRegistries.ENTITY_TYPE,key,
                EntityType.Builder.of(Critter::new,MobCategory.WATER_AMBIENT).sized(.5f,.3f).eyeHeight(.26f).clientTrackingRange(4).build(key));
            TYPES.put(name,type); FabricDefaultAttributeRegistry.register(type,AbstractFish.createAttributes());
            LFC.item("spawn_egg/"+name,p->new SpawnEggItem(p.spawns(type)));
        }
    }
    private static SoundEvent sound(String event)
    { Identifier id=LFC.id("entity.jellyfish."+event); return Registry.register(BuiltInRegistries.SOUND_EVENT,id,SoundEvent.createVariableRangeEvent(id)); }
    private static <T extends AbstractFish> void marine(String name,EntityType.Builder<T> builder)
    {
        ResourceKey<EntityType<?>> key=ResourceKey.create(Registries.ENTITY_TYPE,LFC.id(name));
        EntityType<T> type=Registry.register(BuiltInRegistries.ENTITY_TYPE,key,builder.build(key));
        TYPES.put(name,type); FabricDefaultAttributeRegistry.register(type,AbstractFish.createAttributes());
        LFC.item("bucket/"+name,p->new MobBucketItem(type,RiverWater.SALT,SoundEvents.BUCKET_EMPTY_FISH,p.craftRemainder(Items.BUCKET).stacksTo(1)));
        LFC.item("spawn_egg/"+name,p->new SpawnEggItem(p.spawns(type)));
    }
    static boolean acceptsWater(String name,FluidState state)
    {
        boolean fresh=name.equals("crayfish") || java.util.Arrays.asList(FreshwaterFishes.NAMES).contains(name);
        return fresh ? state.getType()==Fluids.WATER || state.getType()==RiverWater.RIVER
            : state.getType()==RiverWater.SALT || state.getType()==RiverWater.FLOWING_SALT;
    }
    static boolean saltBucket(ItemStack stack)
    { return stack.getItem() instanceof BucketItem bucket && bucket.getContent()==RiverWater.SALT; }
    private static ItemStack bucket(String name) { return new ItemStack(LFC.item("bucket/"+name)); }
    private static void predators(net.minecraft.world.entity.ai.goal.GoalSelector goals,net.minecraft.world.entity.PathfinderMob mob)
    { goals.addGoal(2,new AvoidEntityGoal<>(mob,WaterAnimal.class,8f,5d,5.4d,e->e.getType().builtInRegistryHolder().is(PREDATORS))); }
    private static void avoidPlayers(net.minecraft.world.entity.ai.goal.GoalSelector goals,net.minecraft.world.entity.PathfinderMob mob)
    {
        goals.removeAllGoals(goal->goal instanceof AvoidEntityGoal<?>);
        goals.addGoal(2,WaryGoal.players(mob));
    }
    static final class MarineCod extends Cod
    {
        private String legacySpawnType;
        @Override protected void readAdditionalSaveData(ValueInput in){super.readAdditionalSaveData(in);legacySpawnType=in.getString("neoforge:spawn_type").orElse(null);}
        @Override protected void addAdditionalSaveData(ValueOutput out){super.addAdditionalSaveData(out);if(legacySpawnType!=null)out.putString("neoforge:spawn_type",legacySpawnType);}

        MarineCod(EntityType<? extends Cod> type,Level level) { super(type,level);moveControl=new FreshwaterFishes.FishMovement<>(this); }
        @Override protected void registerGoals(){super.registerGoals();goalSelector.addGoal(1,new FishingHookGoal(this));avoidPlayers(goalSelector,this);predators(goalSelector,this);}
        @Override public ItemStack getBucketItemStack(){return bucket("cod");}
        @Override public boolean canBePickedUpWithBucket(ItemStack stack){return saltBucket(stack);}
        @Override protected float getBlockSpeedFactor(){return level().getBlockState(blockPosition()).is(IGNORED_PLANTS) ? 1f : super.getBlockSpeedFactor();}
        @Override public void playAmbientSound(){if(isInWater()) super.playAmbientSound();}
    }
    static final class MarineTropical extends TropicalFish
    {
        private String legacySpawnType;
        @Override protected void readAdditionalSaveData(ValueInput in){super.readAdditionalSaveData(in);legacySpawnType=in.getString("neoforge:spawn_type").orElse(null);}
        @Override protected void addAdditionalSaveData(ValueOutput out){super.addAdditionalSaveData(out);if(legacySpawnType!=null)out.putString("neoforge:spawn_type",legacySpawnType);}

        MarineTropical(EntityType<? extends TropicalFish> type,Level level) { super(type,level);moveControl=new FreshwaterFishes.FishMovement<>(this); }
        @Override protected void registerGoals(){super.registerGoals();goalSelector.addGoal(1,new FishingHookGoal(this));avoidPlayers(goalSelector,this);predators(goalSelector,this);}
        @Override public ItemStack getBucketItemStack(){return bucket("tropical_fish");}
        @Override public boolean canBePickedUpWithBucket(ItemStack stack){return saltBucket(stack);}
        @Override protected float getBlockSpeedFactor(){return level().getBlockState(blockPosition()).is(IGNORED_PLANTS) ? 1f : super.getBlockSpeedFactor();}
        @Override public void playAmbientSound(){if(isInWater()) super.playAmbientSound();}
    }
    static final class MarinePuffer extends Pufferfish
    {
        private String legacySpawnType;
        @Override protected void readAdditionalSaveData(ValueInput in){super.readAdditionalSaveData(in);legacySpawnType=in.getString("neoforge:spawn_type").orElse(null);}
        @Override protected void addAdditionalSaveData(ValueOutput out){super.addAdditionalSaveData(out);if(legacySpawnType!=null)out.putString("neoforge:spawn_type",legacySpawnType);}

        MarinePuffer(EntityType<? extends Pufferfish> type,Level level) { super(type,level);moveControl=new FreshwaterFishes.FishMovement<>(this); }
        @Override protected void registerGoals(){super.registerGoals();goalSelector.addGoal(1,new FishingHookGoal(this));avoidPlayers(goalSelector,this);predators(goalSelector,this);}
        @Override public ItemStack getBucketItemStack(){return bucket("pufferfish");}
        @Override public boolean canBePickedUpWithBucket(ItemStack stack){return saltBucket(stack);}
        @Override protected float getBlockSpeedFactor(){return level().getBlockState(blockPosition()).is(IGNORED_PLANTS) ? 1f : super.getBlockSpeedFactor();}
        @Override public void playAmbientSound(){if(isInWater()) super.playAmbientSound();}
    }
    static final class Critter extends WaterAnimal
    {
        private String legacySpawnType;
        @Override protected void readAdditionalSaveData(ValueInput in){super.readAdditionalSaveData(in);legacySpawnType=in.getString("neoforge:spawn_type").orElse(null);}
        @Override protected void addAdditionalSaveData(ValueOutput out){super.addAdditionalSaveData(out);if(legacySpawnType!=null)out.putString("neoforge:spawn_type",legacySpawnType);}

        final AnimationState idle=new AnimationState(),hurt=new AnimationState();
        Critter(EntityType<? extends WaterAnimal> type,Level level){super(type,level);}
        @Override protected PathNavigation createNavigation(Level level){return new WaterBoundPathNavigation(this,level);}
        @Override protected void registerGoals()
        {
            super.registerGoals();
            goalSelector.addGoal(3, new LobsterTrapGoal(this));
            goalSelector.addGoal(1,new WaryGoal<>(this,Player.class,8,2,2,e->true)
            {
                @Override public boolean canUse(){return getLastHurtByMob()!=null && super.canUse();}
                @Override public boolean canContinueToUse(){return toAvoid!=null && (!pathNav.isDone() || distanceToSqr(toAvoid)>49);}
            });
            predators(goalSelector,this); goalSelector.addGoal(4,new RandomSwimmingGoal(this,1,30));
        }
        @Override public void tick()
        { if(level().isClientSide()) { idle.animateWhen(getDeltaMovement().lengthSqr()<1e-6,tickCount);hurt.animateWhen(hurtTime>0,tickCount); } super.tick(); }
    }
    static final class Jelly extends AbstractSchoolingFish
    {
        private static final EntityDataAccessor<Integer> VARIANT=SynchedEntityData.defineId(Jelly.class,EntityDataSerializers.INT);
        static final String[] COLORS={"blue","red","yellow","purple","orange"};
        final AnimationState swimming=new AnimationState(),idle=new AnimationState(),thrown=new AnimationState();
        private String legacySpawnType;
        Jelly(EntityType<? extends AbstractSchoolingFish> type,Level level){super(type,level);moveControl=new FreshwaterFishes.FishMovement<>(this);}
        int variant(){return Math.clamp(entityData.get(VARIANT),0,4);}
        void variant(int value){entityData.set(VARIANT,value>=0 && value<5 ? value : 0);}
        @Override protected void defineSynchedData(SynchedEntityData.Builder b){super.defineSynchedData(b);b.define(VARIANT,0);}
        @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level,DifficultyInstance difficulty,EntitySpawnReason reason,SpawnGroupData data)
        { var result=super.finalizeSpawn(level,difficulty,reason,data);variant(level.getRandom().nextInt(5));return result; }
        @Override public void saveToBucketTag(ItemStack stack){super.saveToBucketTag(stack);CustomData.update(DataComponents.BUCKET_ENTITY_DATA,stack,tag->tag.putInt("BucketVariantTag",variant()));}
        @Override public void loadFromBucketTag(CompoundTag tag){super.loadFromBucketTag(tag);tag.getInt("BucketVariantTag").ifPresent(this::variant);}
        @Override protected void addAdditionalSaveData(ValueOutput out){super.addAdditionalSaveData(out);out.putString("Variant",COLORS[variant()]);if(legacySpawnType!=null)out.putString("neoforge:spawn_type",legacySpawnType);}
        @Override protected void readAdditionalSaveData(ValueInput in){super.readAdditionalSaveData(in);String value=in.getStringOr("Variant","blue"); int index=java.util.Arrays.asList(COLORS).indexOf(value);variant(index);legacySpawnType=in.getString("neoforge:spawn_type").orElse(null);}
        @Override public ItemStack getBucketItemStack(){return bucket("jellyfish");}
        @Override public boolean canBePickedUpWithBucket(ItemStack stack){return saltBucket(stack);}
        @Override protected SoundEvent getAmbientSound(){return jellyAmbient;}
        @Override protected SoundEvent getDeathSound(){return jellyDeath;}
        @Override protected SoundEvent getHurtSound(net.minecraft.world.damagesource.DamageSource source){return jellyHurt;}
        @Override protected SoundEvent getFlopSound(){return jellyFlop;}
        @Override public void playAmbientSound(){if(isInWater()) super.playAmbientSound();}
        @Override protected float getBlockSpeedFactor(){return level().getBlockState(blockPosition()).is(IGNORED_PLANTS) ? 1f : super.getBlockSpeedFactor();}
        @Override public void playerTouch(Player player){if(level() instanceof ServerLevel server) player.hurtServer(server,damageSources().mobAttack(this),1f);super.playerTouch(player);}
        @Override public void tick()
        { if(level().isClientSide()) { boolean wet=isInWater(),moving=getDeltaMovement().lengthSqr()>1e-4; swimming.animateWhen(wet&&moving,tickCount);idle.animateWhen(wet&&!moving,tickCount);thrown.animateWhen(!wet,tickCount); } super.tick(); }
    }
    private AquaticExtras(){}
}

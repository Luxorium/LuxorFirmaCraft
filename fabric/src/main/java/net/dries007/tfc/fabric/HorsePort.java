/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.tags.TagKey;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
final class HorsePort extends Horse implements EquineMount {
    static EntityType<HorsePort> TYPE;
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> SEX=net.minecraft.network.syncher.SynchedEntityData.defineId(HorsePort.class,net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Float> FAMILIARITY=net.minecraft.network.syncher.SynchedEntityData.defineId(HorsePort.class,net.minecraft.network.syncher.EntityDataSerializers.FLOAT);
    private final EquineData data=new EquineData(this);
    static void register(){ResourceKey<EntityType<?>> key=ResourceKey.create(Registries.ENTITY_TYPE,LFC.id("horse"));TYPE=Registry.register(BuiltInRegistries.ENTITY_TYPE,key,EntityType.Builder.of(HorsePort::new,MobCategory.CREATURE).sized(1.3964844f,1.6f).eyeHeight(1.52f).passengerAttachments(1.44375f).clientTrackingRange(10).build(key));FabricDefaultAttributeRegistry.register(TYPE,AbstractHorse.createBaseHorseAttributes());LFC.item("spawn_egg/horse",p->new SpawnEggItem(p.spawns(TYPE)));}
    private HorsePort(EntityType<? extends HorsePort> type,Level level){super(type,level);}
    @Override protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder){super.defineSynchedData(builder);builder.define(SEX,true);builder.define(FAMILIARITY,0f);}
    @Override public EquineData tfcAnimal(){return data;}
    @Override public void syncTraits(){entityData.set(SEX,data.male);entityData.set(FAMILIARITY,data.familiarity);}
    @Override public void onSyncedDataUpdated(net.minecraft.network.syncher.EntityDataAccessor<?> key){super.onSyncedDataUpdated(key);if(data!=null){if(key.equals(SEX))data.male=entityData.get(SEX);else if(key.equals(FAMILIARITY))data.familiarity=entityData.get(FAMILIARITY);}}
    /** Trust makes an animal tame here, not staying on its back. */
    // Vanilla bucking must not award ownership before familiarity allows riding.
    @Override public boolean tameWithName(Player player) { return isTamed() && super.tameWithName(player); }
    @Override public boolean isTamed(){return data==null?super.isTamed():data.familiarity>.15f;}
    @Override public float getWalkTargetValue(net.minecraft.core.BlockPos pos,net.minecraft.world.level.LevelReader level){return level.getBlockState(pos.below()).is(VanillaWildlife.block("bush_plantable_on"))?10:level.getPathfindingCostFromLightLevels(pos);}
    @Override public boolean isInWall(){return !level().isClientSide()&&super.isInWall();}
    @Override protected void pushEntities(){if(!level().isClientSide())super.pushEntities();}
    @Override public boolean canAgeUp(){return false;}
    @Override public boolean removeWhenFarAway(double distance){return false;}
    @Override protected void registerGoals(){
        super.registerGoals();goalSelector.removeAllGoals(goal->goal instanceof net.minecraft.world.entity.ai.goal.TemptGoal);
        goalSelector.addGoal(3,new net.minecraft.world.entity.ai.goal.TemptGoal(this,1.25,stack->data.tempting(stack),false));
        var predators=TagKey.create(Registries.ENTITY_TYPE,LFC.id("land_predators"));
        goalSelector.addGoal(5,new net.minecraft.world.entity.ai.goal.AvoidEntityGoal<>(this,net.minecraft.world.entity.PathfinderMob.class,8f,1.6,1.4,e->e.getType().builtInRegistryHolder().is(predators)));
    }
    @Override protected float getBlockSpeedFactor(){return level().getBlockState(blockPosition()).is(TagKey.create(Registries.BLOCK,LFC.id("animal_ignored_plants")))?1f:super.getBlockSpeedFactor();}
    @Override public Component getTypeName(){return Component.translatable(getType().getDescriptionId()+"."+(data.male?"male":"female"));}
    @Override public boolean isFood(ItemStack stack){return data.food(stack);}
    @Override public InteractionResult fedFood(Player player,ItemStack stack){return data.feed(player,stack);}
    @Override public boolean canMate(Animal other){return data.canMate(other);}
    @Override public AgeableMob getBreedOffspring(ServerLevel level,AgeableMob other){return data.offspring(level,other);}
    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level,DifficultyInstance difficulty,EntitySpawnReason reason,SpawnGroupData group){var result=super.finalizeSpawn(level,difficulty,reason,group);if(reason!=EntitySpawnReason.BREEDING)data.init(level.getLevel());return result;}
    @Override public void tick(){super.tick();data.tick();}
    @Override public boolean canBeLeashed(){return !data.overburdened&&super.canBeLeashed();}
    @Override public boolean hurtServer(ServerLevel server,net.minecraft.world.damagesource.DamageSource source,float amount){return !data.blocked()&&super.hurtServer(server,source,amount);}
    @Override public InteractionResult mobInteract(Player player,InteractionHand hand){if(data.blocked()){if(!level().isClientSide())player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("This animal contains unsupported saved data"));return InteractionResult.CONSUME;}if(isFood(player.getItemInHand(hand)))return data.feed(player,player.getItemInHand(hand));if(isTamed()&&!isBaby()&&!player.isSecondaryUseActive()&&player.getItemInHand(hand).isEmpty()&&getOwnerReference()==null)tameWithName(player);return super.mobInteract(player,hand);}
    @Override protected void readAdditionalSaveData(ValueInput in){super.readAdditionalSaveData(in);data.load(in);}
    @Override protected void addAdditionalSaveData(ValueOutput out){super.addAdditionalSaveData(out);data.save(out);}
}

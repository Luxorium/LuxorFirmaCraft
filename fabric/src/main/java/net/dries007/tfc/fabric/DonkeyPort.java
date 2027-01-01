/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractChestedHorse;
import net.minecraft.world.entity.animal.equine.Donkey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Original donkey identity and chest item, backed by the native chested-horse inventory. */
class DonkeyPort extends Donkey implements EquineMount {
    static EntityType<DonkeyPort> TYPE;
    private static final EntityDataAccessor<ItemStack> PACK=SynchedEntityData.defineId(DonkeyPort.class,EntityDataSerializers.ITEM_STACK);
    private static final TagKey<Item> CHESTS=TagKey.create(Registries.ITEM,net.minecraft.resources.Identifier.fromNamespaceAndPath("c","chests/wooden"));
    private static final TagKey<Item> CARRIED=TagKey.create(Registries.ITEM,LFC.id("carried_by_horse"));
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> SEX=net.minecraft.network.syncher.SynchedEntityData.defineId(DonkeyPort.class,net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Float> FAMILIARITY=net.minecraft.network.syncher.SynchedEntityData.defineId(DonkeyPort.class,net.minecraft.network.syncher.EntityDataSerializers.FLOAT);
    private final EquineData data=new EquineData(this);
    private Tag unresolvedPack,unresolvedItems;
    static void register(){
        ResourceKey<EntityType<?>> key=ResourceKey.create(Registries.ENTITY_TYPE,LFC.id("donkey"));
        TYPE=Registry.register(BuiltInRegistries.ENTITY_TYPE,key,EntityType.Builder.of(DonkeyPort::new,MobCategory.CREATURE).sized(1.3964844f,1.5f).eyeHeight(1.425f).passengerAttachments(1.1125f).clientTrackingRange(10).build(key));
        FabricDefaultAttributeRegistry.register(TYPE,AbstractChestedHorse.createBaseChestedHorseAttributes());
        LFC.item("spawn_egg/donkey",p->new SpawnEggItem(p.spawns(TYPE)));
        HorsePort.register(); MulePort.register(); CamelPort.register();
    }
    DonkeyPort(EntityType<? extends DonkeyPort> type,Level level){super(type,level);}
    @Override public EquineData tfcAnimal(){return data;}
    @Override public void syncTraits(){entityData.set(SEX,data.male);entityData.set(FAMILIARITY,data.familiarity);}
    @Override public void onSyncedDataUpdated(net.minecraft.network.syncher.EntityDataAccessor<?> key){super.onSyncedDataUpdated(key);if(data!=null){if(key.equals(SEX))data.male=entityData.get(SEX);else if(key.equals(FAMILIARITY))data.familiarity=entityData.get(FAMILIARITY);}}
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder){super.defineSynchedData(builder);builder.define(PACK,ItemStack.EMPTY);builder.define(SEX,true);builder.define(FAMILIARITY,0f);}
    ItemStack pack(){return entityData.get(PACK);} void setPack(ItemStack item){entityData.set(PACK,item.copy());}
    private boolean blocked(){return unresolvedPack!=null||unresolvedItems!=null||data.blocked();}
    @Override public boolean hasChest(){ItemStack stack=pack();return !stack.isEmpty()?stack.is(CHESTS):super.hasChest();}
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
    @Override public void tick(){super.tick();if(!blocked()&&(unresolvedPack==null))data.overburdened=SurvivalBurden.count(inventory)!=0;data.tick();}
    @Override public boolean canBeLeashed(){return !data.overburdened&&super.canBeLeashed();}
    @Override public boolean hurtServer(ServerLevel server,net.minecraft.world.damagesource.DamageSource source,float amount){return !blocked()&&super.hurtServer(server,source,amount);}
    @Override public InteractionResult mobInteract(Player player,InteractionHand hand){
        ItemStack stack=player.getItemInHand(hand);
        if(blocked()){if(!level().isClientSide())player.sendOverlayMessage(Component.literal("This animal contains unsupported saved data"));return InteractionResult.CONSUME;}
        if(isFood(stack))return data.feed(player,stack);
        if(isTamed()&&!isBaby()&&player.isSecondaryUseActive()&&!pack().isEmpty()&&!hasChest()&&stack.isEmpty()){
            if(level() instanceof ServerLevel){player.getInventory().placeItemBackInInventory(pack().copy(),net.minecraft.util.Prediction.SERVER_ONLY);setPack(ItemStack.EMPTY);}
            return InteractionResult.SUCCESS;
        }
        if(isTamed()&&!isBaby()&&player.isSecondaryUseActive()&&!pack().isEmpty()&&!hasChest()&&!stack.isEmpty()){
            if(level().isClientSide()||EquineBarrelFluid.fill(this,player,hand))return InteractionResult.SUCCESS;
        }
        if(isTamed()&&!isBaby()&&!isVehicle()&&pack().isEmpty()&&!hasChest()&&stack.is(CARRIED)){
            if(level() instanceof ServerLevel){setPack(stack.copyWithCount(1));setChest(stack.is(CHESTS));createInventory();stack.consume(1,player);playChestEquipsSound();}
            return InteractionResult.SUCCESS;
        }
        if(isTamed()&&!isBaby()&&!player.isSecondaryUseActive()&&stack.isEmpty()&&getOwnerReference()==null)tameWithName(player);
        return super.mobInteract(player,hand);
    }
    @Override public SlotAccess getSlot(int slot){
        if(slot!=CHEST_SLOT_OFFSET)return super.getSlot(slot);
        return new SlotAccess(){public ItemStack get(){return pack().copy();}public boolean set(ItemStack item){if(blocked()||(!item.isEmpty()&&!item.is(CARRIED)))return false;if(hasChest()&&!inventory.isEmpty())return false;setPack(item);setChest(item.is(CHESTS));createInventory();return true;}};
    }
    @Override protected void dropEquipment(ServerLevel level){ItemStack pack=pack().copy();if(!pack.isEmpty()){setPack(ItemStack.EMPTY);setChest(false);}super.dropEquipment(level);if(!pack.isEmpty())spawnAtLocation(level,pack);}
    @Override protected void readAdditionalSaveData(ValueInput in){
        Tag rawPack=in.read("chestItem",PotteryLegacyComponents.RAW_TAG).orElse(null);unresolvedPack=null;
        if(rawPack!=null&&!(rawPack instanceof CompoundTag c&&c.isEmpty())){var parsed=in.read("chestItem",ItemStack.CODEC);if(parsed.isPresent())setPack(parsed.get());else unresolvedPack=rawPack.copy();}else setPack(ItemStack.EMPTY);
        super.readAdditionalSaveData(in);data.load(in);unresolvedItems=null;
        Tag raw=in.read("Items",PotteryLegacyComponents.RAW_TAG).orElse(null);
        if(raw!=null){var decoded=ItemStackWithSlot.CODEC.listOf().parse(in.lookup().createSerializationContext(NbtOps.INSTANCE),raw).result();boolean legacy=!in.getBooleanOr("lfc:equine_migrated",false)&&!in.getBooleanOr("lfc:vanilla_donkey",false);int offset=legacy?2:0;
            if(decoded.isEmpty()||!hasChest()||decoded.get().stream().anyMatch(i->i.slot()<offset||i.slot()-offset>=inventory.getContainerSize())||decoded.get().stream().map(ItemStackWithSlot::slot).distinct().count()!=decoded.get().size())unresolvedItems=raw.copy();
            else {inventory.clearContent();for(var item:decoded.get())inventory.setItem(item.slot()-offset,item.stack());}
        }
    }
    @Override protected void addAdditionalSaveData(ValueOutput out){super.addAdditionalSaveData(out);data.save(out);if(unresolvedPack!=null)out.store("chestItem",PotteryLegacyComponents.RAW_TAG,unresolvedPack);else if(!pack().isEmpty())out.store("chestItem",ItemStack.CODEC,pack());if(unresolvedItems!=null)out.store("Items",PotteryLegacyComponents.RAW_TAG,unresolvedItems);}
}

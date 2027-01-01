/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import net.dries007.tfc.fabric.config.TFCConfig;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
/** Two original camel IDs, native camel riding/poses, TFC food, wool and calendar traits. */
final class CamelPort extends Camel implements EquineMount {
    static EntityType<CamelPort> DROMEDARY,BACTRIAN;
    private static final EntityDataAccessor<Boolean> SEX=SynchedEntityData.defineId(CamelPort.class,EntityDataSerializers.BOOLEAN),WOOL=SynchedEntityData.defineId(CamelPort.class,EntityDataSerializers.BOOLEAN),OLD=SynchedEntityData.defineId(CamelPort.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> FAMILIARITY=SynchedEntityData.defineId(CamelPort.class,EntityDataSerializers.FLOAT);
    private final EquineData data=new EquineData(this);private final boolean bactrian;private long produced;
    static void register(){DROMEDARY=register("dromedary_camel",false);BACTRIAN=register("bactrian_camel",true);}
    private static EntityType<CamelPort> register(String name,boolean bactrian){ResourceKey<EntityType<?>> key=ResourceKey.create(Registries.ENTITY_TYPE,LFC.id(name));var type=Registry.register(BuiltInRegistries.ENTITY_TYPE,key,EntityType.Builder.<CamelPort>of((t,l)->new CamelPort(t,l,bactrian),MobCategory.CREATURE).sized(1.7f,2.375f).eyeHeight(2.275f).clientTrackingRange(10).build(key));FabricDefaultAttributeRegistry.register(type,Camel.createBaseHorseAttributes().add(Attributes.MAX_HEALTH,32).add(Attributes.MOVEMENT_SPEED,.1).add(Attributes.JUMP_STRENGTH,.42).add(Attributes.STEP_HEIGHT,1.5));LFC.item("spawn_egg/"+name,p->new SpawnEggItem(p.spawns(type)));return type;}
    private CamelPort(EntityType<? extends CamelPort> type,Level level,boolean bactrian){super(type,level);this.bactrian=bactrian;}
    boolean bactrian(){return bactrian;} boolean hasWool(){return bactrian&&entityData.get(WOOL);} boolean isOld(){return entityData.get(OLD);}
    @Override protected void defineSynchedData(SynchedEntityData.Builder b){super.defineSynchedData(b);b.define(SEX,true);b.define(FAMILIARITY,0f);b.define(WOOL,true);b.define(OLD,false);}
    @Override public EquineData tfcAnimal(){return data;}
    @Override public void syncTraits(){entityData.set(SEX,data.male);entityData.set(FAMILIARITY,data.familiarity);}
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key){super.onSyncedDataUpdated(key);if(data!=null){if(key.equals(SEX))data.male=entityData.get(SEX);else if(key.equals(FAMILIARITY))data.familiarity=entityData.get(FAMILIARITY);}}
    // Vanilla bucking must not award ownership before familiarity allows riding.
    @Override public boolean tameWithName(Player player) { return isTamed() && super.tameWithName(player); }
    @Override public boolean isTamed(){return data==null?super.isTamed():data.familiarity>.15f;}
    @Override public float getWalkTargetValue(net.minecraft.core.BlockPos pos,net.minecraft.world.level.LevelReader level){return level.getBlockState(pos.below()).is(VanillaWildlife.block("bush_plantable_on"))?10:level.getPathfindingCostFromLightLevels(pos);}
    @Override public boolean isInWall(){return !level().isClientSide()&&super.isInWall();}
    @Override protected void pushEntities(){if(!level().isClientSide())super.pushEntities();}
    @Override public void setInLove(Player player){} // Camels breed on their own.
    @Override protected net.minecraft.world.entity.ai.Brain<Camel> makeBrain(net.minecraft.world.entity.ai.Brain.Packed packed){return LivestockBrain.makeCamel(this,packed);}
    @Override protected void customServerAiStep(ServerLevel server){getBrain().tick(server,this);LivestockBrain.updateCamel(this);}
    @Override protected boolean canAddPassenger(net.minecraft.world.entity.Entity passenger){return bactrian?getPassengers().size()<=1:super.canAddPassenger(passenger);}
    @Override protected net.minecraft.world.phys.Vec3 getPassengerAttachmentPoint(net.minecraft.world.entity.Entity entity,net.minecraft.world.entity.EntityDimensions dimensions,float scale){
        if(!bactrian)return super.getPassengerAttachmentPoint(entity,dimensions,scale);
        // Riders sit between the two humps.
        return new net.minecraft.world.phys.Vec3(0,isRemoved()?.01f:((net.dries007.tfc.fabric.mixin.CamelAccessor)(Camel)this).tfc$bodyOffset(true,0,dimensions,scale),0);
    }
    @Override public boolean isInvulnerableTo(ServerLevel server,net.minecraft.world.damagesource.DamageSource source){return !bactrian&&source.is(net.minecraft.world.damagesource.DamageTypes.CACTUS)||super.isInvulnerableTo(server,source);}
    @Override public boolean canAgeUp(){return false;}
    @Override public boolean removeWhenFarAway(double distance){return false;}
    @Override public boolean isFood(ItemStack stack){return data.food(stack);}
    @Override public InteractionResult fedFood(Player player,ItemStack stack){return data.feed(player,stack);}
    @Override public boolean canMate(Animal other){return data.canMate(other);}
    @Override public CamelPort getBreedOffspring(ServerLevel level,AgeableMob other){return (CamelPort)data.offspring(level,other);}
    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor world,DifficultyInstance d,EntitySpawnReason reason,SpawnGroupData group){var result=super.finalizeSpawn(world,d,reason,group);if(reason!=EntitySpawnReason.BREEDING)data.init(world.getLevel());return result;}
    @Override public void tick(){super.tick();data.tick();if(level() instanceof ServerLevel server&&server.getGameTime()%20==0&&bactrian){entityData.set(WOOL,produced<=0||CalendarSystem.playerTicks(server)>=produced+TFCConfig.server(level()).bactrianCamelConfig.produceTicks().get());entityData.set(OLD,data.lastAge==2);}}
    @Override protected float getRiddenSpeed(Player player){return (float)getAttributeValue(Attributes.MOVEMENT_SPEED)+(player.isSprinting()&&getJumpCooldown()==0?bactrian?.0875f:.12f:0);}
    @Override protected float getBlockSpeedFactor(){return level().getBlockState(blockPosition().below()).is(TagKey.create(Registries.BLOCK,LFC.id("camel_faster_on")))?1.2f:super.getBlockSpeedFactor();}
    @Override public boolean hurtServer(ServerLevel server,net.minecraft.world.damagesource.DamageSource source,float amount){return !data.blocked()&&super.hurtServer(server,source,amount);}
    @Override public InteractionResult mobInteract(Player player,InteractionHand hand){ItemStack stack=player.getItemInHand(hand);if(data.blocked()){if(!level().isClientSide())player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("tfc.fabric.recovery", getName()));return InteractionResult.CONSUME;}if(isFood(stack))return data.feed(player,stack);
        if (bactrian && stack.is(TagKey.create(Registries.ITEM, net.minecraft.resources.Identifier.parse("c:tools/shear"))))
        {
            if (level() instanceof ServerLevel server && isAlive() && !isBaby() && data.lastAge == 1
                && data.familiarity > TFCConfig.server(level()).bactrianCamelConfig.produceFamiliarity().get().floatValue() && hasWool())
            {
                produced = CalendarSystem.playerTicks(server);
                entityData.set(WOOL, false);
                server.playSound(null, this, SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS);
                final var product = new AnimalProduct(AnimalProduct.Kind.WOOL, server, this, player, stack,
                    new ItemStack(LFC.item("wool"), data.familiarity > .99f ? 2 : 1));
                if (product.accepted()) data.uses = product.applyUses(data.uses);
                final ItemStack wool = product.item();
                if (!wool.isEmpty()) spawnAtLocation(server, wool);
                stack.hurtAndBreak(1, player, hand);
                return InteractionResult.SUCCESS_SERVER;
            }
            return InteractionResult.CONSUME;
        }
        if(isBaby())return stack.isEmpty()?InteractionResult.PASS:stack.interactLivingEntity(player,this,hand);
        if(isTamed()&&player.isSecondaryUseActive()){openCustomInventoryScreen(player);return InteractionResult.SUCCESS;}
        if(isVehicle())return InteractionResult.PASS;
        if(!stack.isEmpty()){
            final InteractionResult used=stack.interactLivingEntity(player,this,hand);if(used.consumesAction())return used;
            if(!isTamed()){makeMad();return InteractionResult.SUCCESS;}
            if(isEquippableInSlot(stack,net.minecraft.world.entity.EquipmentSlot.BODY)||!isSaddled()&&stack.is(net.minecraft.world.item.Items.SADDLE)){openCustomInventoryScreen(player);return InteractionResult.SUCCESS;}
        }
        if(isTamed()&&getOwnerReference()==null)tameWithName(player);if(canAddPassenger(player))doPlayerRide(player);return InteractionResult.SUCCESS;}
    @Override protected void readAdditionalSaveData(ValueInput in){super.readAdditionalSaveData(in);data.load(in);produced=in.getLongOr("produced",0);if(level() instanceof ServerLevel s)entityData.set(WOOL,produced<=0||CalendarSystem.playerTicks(s)>=produced+TFCConfig.server(level()).bactrianCamelConfig.produceTicks().get());entityData.set(OLD,data.lastAge==2);}
    @Override protected void addAdditionalSaveData(ValueOutput out){super.addAdditionalSaveData(out);data.save(out);if(bactrian)out.putLong("produced",produced);}
}

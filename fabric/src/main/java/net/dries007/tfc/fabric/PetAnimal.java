/* Adapted from TFC TamableMammal, Dog and TFCCat, licensed under EUPL 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.animals.AnimalConfig;
import net.dries007.tfc.fabric.config.animals.MammalConfig;
import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.feline.CatSoundVariants;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

final class PetAnimal extends LivestockAnimal implements OwnableEntity
{
    static final Map<String,EntityType<PetAnimal>> TYPES=new LinkedHashMap<>();
    static Consumer<PetAnimal> CLIENT_OPEN;
    private static final EntityDataAccessor<Optional<EntityReference<LivingEntity>>> OWNER=SynchedEntityData.defineId(PetAnimal.class,EntityDataSerializers.OPTIONAL_LIVING_ENTITY_REFERENCE);
    private static final EntityDataAccessor<Byte> FLAGS=SynchedEntityData.defineId(PetAnimal.class,EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> COLOR=SynchedEntityData.defineId(PetAnimal.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> VARIANT=SynchedEntityData.defineId(PetAnimal.class,EntityDataSerializers.STRING);
    enum Command { RELAX, HOME, SIT, FOLLOW, HUNT }
    private Command command=Command.RELAX;
    private long pregnant=-1; private CompoundTag genes, legacyAttachments, legacyBrain; private List<CompoundTag> legacyAttributes;
    private boolean refresh=true;

    static void register()
    {
        PetCommand.register();
        for(String name : new String[]{"cat","dog"})
        {
            var key=ResourceKey.<EntityType<?>>create(Registries.ENTITY_TYPE,LFC.id(name));
            var builder=EntityType.Builder.of(PetAnimal::new,MobCategory.CREATURE);
            if(name.equals("cat"))builder.sized(.6f,.7f).eyeHeight(.35f).clientTrackingRange(8); else builder.sized(.6f,.85f).eyeHeight(.68f).clientTrackingRange(10);
            var type=Registry.register(BuiltInRegistries.ENTITY_TYPE,key,builder.build(key)); TYPES.put(name,type);
            FabricDefaultAttributeRegistry.register(type,net.minecraft.world.entity.animal.Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH,20).add(Attributes.MOVEMENT_SPEED,.3).add(Attributes.ATTACK_DAMAGE,2));
            LFC.item("spawn_egg/"+name,p->new SpawnEggItem(p.spawns(type)));
        }
    }
    PetAnimal(EntityType<? extends PetAnimal> type,Level level) { super(type,level); getNavigation().setCanFloat(true); }
    @Override String species() { return BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath(); }
    @Override public net.minecraft.world.entity.SpawnGroupData finalizeSpawn(net.minecraft.world.level.ServerLevelAccessor world, net.minecraft.world.DifficultyInstance difficulty, EntitySpawnReason reason, net.minecraft.world.entity.SpawnGroupData group)
    {
        var result=super.finalizeSpawn(world,difficulty,reason,group);
        if(species().equals("cat") && reason!=EntitySpawnReason.BREEDING)
        {
            // Every kind of cat can appear under a full moon, and the black one lives in swamp huts.
            final boolean hut=world.getLevel().structureManager().getStructureWithPieceAt(blockPosition(),net.minecraft.tags.StructureTags.CATS_SPAWN_AS_BLACK)!=null;
            String[] defaults={"tabby","black","red","siamese","british_shorthair","calico","persian","ragdoll","white","jellie","all_black"};
            var id=net.minecraft.resources.Identifier.withDefaultNamespace(hut?"all_black":defaults[random.nextInt(defaults.length-(fullMoon(world.getLevel())?0:1))]);
            if(hut)setPersistenceRequired();
            world.getLevel().registryAccess().lookupOrThrow(Registries.CAT_VARIANT).get(ResourceKey.create(Registries.CAT_VARIANT,id))
                .ifPresent(holder->entityData.set(VARIANT,id.toString()));
        }
        return result;
    }
    private static boolean fullMoon(ServerLevel level) { return Math.floorMod(Math.floorDiv(CalendarSystem.now(level).ticks(),CalendarDate.DAY),8)==0; }
    MammalConfig mammal()
    {
        final var config = TFCConfig.server(level());
        return species().equals("cat") ? config.catConfig : config.dogConfig;
    }
    @Override AnimalConfig animalConfig() { return mammal().inner(); }
    @Override boolean isPregnantForDisplay() { return fertilized && pregnant > 0; }
    @Override boolean readyToMate(long now) { return pregnant<=0 && super.readyToMate(now); }
    @Override void describe(Player player) { if(fertilized&&!male())player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("tfc.tooltip.animal.pregnant",getName())); }
    @Override protected Brain<?> makeBrain(Brain.Packed packed) { return PetBrain.make(this,packed); }
    @SuppressWarnings("unchecked") @Override public Brain<PetAnimal> getBrain() { return (Brain<PetAnimal>)super.getBrain(); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b)
    { super.defineSynchedData(b); b.define(OWNER,Optional.empty()); b.define(FLAGS,(byte)0); b.define(COLOR,DyeColor.WHITE.getId()); b.define(VARIANT,"minecraft:black"); }
    @Override public EntityReference<LivingEntity> getOwnerReference() { return entityData.get(OWNER).orElse(null); }
    UUID ownerId() { var ref=getOwnerReference();return ref==null?null:ref.getUUID(); }
    void ownerId(UUID id) { entityData.set(OWNER,Optional.ofNullable(id==null?null:EntityReference.of(id))); }
    boolean isOwnedBy(Player player) { return player!=null && player.getUUID().equals(ownerId()); }
    boolean sitting() { return (entityData.get(FLAGS)&4)!=0; }
    boolean sleeping() { return (entityData.get(FLAGS)&1)!=0; }
    @Override public boolean isSleeping() { return sleeping(); }
    private float interest,oldInterest;
    /** A sitting dog tilts its head at its owner. */
    float headRoll(float partial) { return net.minecraft.util.Mth.lerp(partial,oldInterest,interest)*.15f*(float)Math.PI; }
    @Override public void tick()
    {
        super.tick();
        if (level() instanceof ServerLevel server && server.getGameTime() % 20 == 0 && !male() && pregnant > 0
            && fertilized && CalendarSystem.now(server).totalDays() >= pregnant + mammal().gestationDays().get()) birth(server);
        if(level().isClientSide()) { oldInterest=interest;interest+=.4f*(((entityData.get(FLAGS)&8)!=0?1:0)-interest); }
        if (level().isClientSide() && isSleeping() && getRandom().nextInt(10)==0) level().addParticle(Particles.SLEEP,getX(),getY()+getEyeHeight(),getZ(),.01,.05,.01);
    }
    void flags(int mask,boolean value) { byte flags=entityData.get(FLAGS);entityData.set(FLAGS,(byte)(value?flags|mask:flags&~mask)); }
    DyeColor collar() { return DyeColor.byId(entityData.get(COLOR)); }
    String variant() { return entityData.get(VARIANT); }
    Command command() { return command; }
    @Override public boolean canAttack(LivingEntity entity)
    {
        if(ownerId()!=null && ownerId().equals(entity.getUUID()))return false;
        var tag=TagKey.create(Registries.ENTITY_TYPE,LFC.id(species().equals("cat")?"hunted_by_cats":"hunted_by_dogs"));
        return super.canAttack(entity) && (entity.getType().builtInRegistryHolder().is(tag)||species().equals("dog")&&entity instanceof Monster);
    }
    Optional<? extends LivingEntity> attackTarget()
    {
        if(frightened())return Optional.empty();
        if(getOwner() instanceof ServerPlayer owner)
        {
            LivingEntity target=owner.getLastHurtByMob();
            if(target!=null&&canAttack(target)&&owner.tickCount<owner.getLastHurtByMobTimestamp()+120)return Optional.of(target);
            target=owner.getLastHurtMob();
            if(target!=null&&canAttack(target)&&owner.tickCount<owner.getLastHurtMobTimestamp()+120)return Optional.of(target);
        }
        return getBrain().getMemory(MemoryModuleType.HURT_BY_ENTITY);
    }
    /** At home only pests and attackers are fought. */
    Optional<? extends LivingEntity> unwantedTarget()
    {
        if(frightened())return Optional.empty();
        final var attacker=getBrain().getMemory(MemoryModuleType.HURT_BY_ENTITY);
        return attacker.isPresent()?attacker:getBrain().getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES).flatMap(near->near.findClosest(e->e instanceof PestAnimal));
    }
    boolean frightened() { return getHealth()<5||isOnFire(); }
    void refresh() { refresh=true; }
    void receiveCommand(ServerPlayer player,Command requested)
    {
        if(!isOwnedBy(player)) { player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("tfc.pet.not_owner"));return; }
        if(requested==Command.SIT && (getHealth()<5 || species().equals("cat")&&random.nextFloat()<.1f))
        { player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("tfc.pet.will_not_listen"));return; }
        if(species().equals("cat"))SoundEvents.CAT_SOUNDS.get(CatSoundVariants.SoundSet.CLASSIC).adultSounds().purreowSound().ifPresent(sound->playSound(sound.value(),getSoundVolume(),getVoicePitch()));
        flags(1,false); flags(4,requested==Command.SIT);
        if(requested==Command.HOME)
        { getBrain().setMemory(MemoryModuleType.HOME,GlobalPos.of(level().dimension(),player.blockPosition())); requested=Command.RELAX; }
        if(requested==Command.SIT) { getBrain().setMemory(PetBrain.SIT_TIME,CalendarSystem.playerTicks(player.level()));getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);getNavigation().stop(); }
        else getBrain().eraseMemory(PetBrain.SIT_TIME);
        command=requested; refresh=true;
    }
    @Override void tickBrain(ServerLevel server)
    {
        Brain<PetAnimal> brain=getBrain();
        if(refresh)
        {
            brain.setActiveActivityIfPossible(switch(command){case SIT -> PetBrain.SIT;case FOLLOW -> PetBrain.FOLLOW;case HUNT -> PetBrain.HUNT;default -> PetBrain.HOME;});
            refresh=false;
        }
        brain.tick(server,this);
        PetBrain.update(this,server,tickCount%20==0);
    }
    void relax(boolean home)
    {
        flags(4,false);flags(1,false);command=Command.RELAX;
        getBrain().setActiveActivityIfPossible(home?PetBrain.HOME:net.minecraft.world.entity.schedule.Activity.IDLE);
    }
    void startFleeing(LivingEntity from)
    {
        if(sitting())command=Command.RELAX;
        flags(4,false);flags(1,false);LivestockBrain.flee(this,from);
    }
    @Override public void die(DamageSource source)
    {
        final var message=getCombatTracker().getDeathMessage();
        super.die(source);
        if(dead && level() instanceof ServerLevel server && getOwner() instanceof ServerPlayer owner && server.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.SHOW_DEATH_MESSAGES))owner.sendSystemMessage(message);
    }
    @Override public AgeableMob getBreedOffspring(ServerLevel server,AgeableMob other)
    {
        if(male())return null;
        if(other==this)return baby(server);
        if(other instanceof PetAnimal father && father.getType()==getType() && father.male() && !fertilized)
        {
            fertilized=true;pregnant=CalendarSystem.now(server).totalDays();genes=new CompoundTag();
            genes.putInt("size",geneticSize()+father.geneticSize());genes.putBoolean("runt",random.nextInt(20)==0);
            if(ownerId()!=null)genes.putIntArray("owner",UUIDUtil.uuidToIntArray(ownerId()));
            if(species().equals("cat"))genes.putString("variant",random.nextBoolean()?variant():father.variant());
            fed=father.fed=CalendarSystem.playerTicks(server)-DAY;father.uses+=5;
        }
        return null;
    }
    private PetAnimal baby(ServerLevel server)
    {
        PetAnimal baby=TYPES.get(species()).create(server,EntitySpawnReason.BREEDING); if(baby==null)return null;
        baby.bornTo(this,CalendarSystem.playerTicks(server));
        if(genes!=null)
        {
            baby.setGeneticSize(genes.getBooleanOr("runt",false)?1:(int)Math.floor(genes.getIntOr("size",16)/2.0+random.nextInt(7)-3));
            genes.getIntArray("owner").filter(a->a.length==4).ifPresent(a->baby.ownerId(UUIDUtil.uuidFromIntArray(a)));
            baby.entityData.set(VARIANT,genes.getStringOr("variant","minecraft:black"));
        }
        return baby;
    }
    private void birth(ServerLevel server)
    {
        boolean success=false;int count=net.minecraft.util.Mth.nextInt(random, 1, mammal().childCount().get());
        for(int i=0;i<count;i++){PetAnimal baby=baby(server);if(baby!=null){baby.setPos(position());success|=server.addFreshEntity(baby);}}
        if(success){pregnant=-1;fertilized=false;genes=null;uses+=10;}
    }
    @Override public InteractionResult mobInteract(Player player,InteractionHand hand)
    {
        ItemStack held=player.getItemInHand(hand); DyeColor color=held.get(DataComponents.DYE);
        if(color!=null && color!=collar()) { if(level() instanceof ServerLevel){entityData.set(COLOR,color.getId());if(!player.getAbilities().instabuild)held.shrink(1);}return InteractionResult.SUCCESS; }
        if(held.isEmpty()&&player.isShiftKeyDown()&&isOwnedBy(player)&&!isOnFire())
        { if(level().isClientSide()&&CLIENT_OPEN!=null)CLIENT_OPEN.accept(this);return InteractionResult.SUCCESS; }
        if(level() instanceof ServerLevel server && ownerId()==null && isFood(held) && hungry(CalendarSystem.playerTicks(server)) && familiarity()+.06f>.15f)
        { ownerId(player.getUUID()); server.sendParticles(net.minecraft.core.particles.ParticleTypes.HEART,getRandomX(1),getRandomY()+.5,getRandomZ(1),7,random.nextGaussian()*.02,random.nextGaussian()*.02,random.nextGaussian()*.02,1);
            if(player instanceof ServerPlayer tamer)net.minecraft.advancements.triggers.CriteriaTriggers.TAME_ANIMAL.trigger(tamer,this); }
        return super.mobInteract(player,hand);
    }
    @Override protected void addAdditionalSaveData(ValueOutput out)
    {
        super.addAdditionalSaveData(out); if(ownerId()!=null)out.store("Owner",UUIDUtil.CODEC,ownerId());
        out.putInt("command",command.ordinal());out.putByte("petFlags",entityData.get(FLAGS));out.putInt("CollarColor",collar().getId());
        out.putString("variant",variant());out.putLong("pregnant",pregnant);if(genes!=null)out.store("genes",CompoundTag.CODEC,genes);
        if(legacyAttachments!=null)out.store("neoforge:attachments",CompoundTag.CODEC,legacyAttachments);
        if(legacyBrain!=null)out.store("lfc:legacy_brain",CompoundTag.CODEC,legacyBrain);
        if(legacyAttributes!=null)out.store("lfc:legacy_attributes",CompoundTag.CODEC.listOf(),legacyAttributes);
        out.putBoolean("lfc:pet_migrated",true);
    }
    @Override protected void readAdditionalSaveData(ValueInput in)
    {
        super.readAdditionalSaveData(in);ownerId(in.read("Owner",UUIDUtil.CODEC).orElse(null));
        int id=in.getIntOr("command",0);command=Command.values()[Math.clamp(id,0,Command.values().length-1)];entityData.set(FLAGS,in.getByteOr("petFlags",(byte)0));
        entityData.set(COLOR,in.getIntOr("CollarColor",DyeColor.WHITE.getId()));entityData.set(VARIANT,in.getStringOr("variant","minecraft:black"));
        pregnant=in.getLongOr("pregnant",-1);genes=in.read("genes",CompoundTag.CODEC).orElse(null);legacyAttachments=in.read("neoforge:attachments",CompoundTag.CODEC).orElse(null);
        legacyAttributes=in.read("lfc:legacy_attributes",CompoundTag.CODEC.listOf()).orElse(null);
        legacyBrain=in.read("lfc:legacy_brain",CompoundTag.CODEC).orElse(null);
        if(!in.getBooleanOr("lfc:pet_migrated",false))
        {
            if(legacyBrain==null)legacyBrain=in.read("Brain",CompoundTag.CODEC).orElse(null);
            var attributes=in.read("attributes",CompoundTag.CODEC.listOf()).orElse(null);
            if(attributes!=null)
            {
                legacyAttributes=attributes;
                for(CompoundTag attribute:attributes)
                {
                    net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> key=switch(attribute.getStringOr("id","").replace("minecraft:generic.","minecraft:")) {
                        case "minecraft:max_health" -> Attributes.MAX_HEALTH; case "minecraft:movement_speed" -> Attributes.MOVEMENT_SPEED;
                        case "minecraft:scale" -> Attributes.SCALE; case "minecraft:follow_range" -> Attributes.FOLLOW_RANGE;
                        case "minecraft:step_height" -> Attributes.STEP_HEIGHT; case "minecraft:attack_damage" -> Attributes.ATTACK_DAMAGE;
                        default -> null;
                    };
                    if(key!=null && getAttribute(key)!=null)getAttribute(key).setBaseValue(attribute.getDoubleOr("base",getAttribute(key).getBaseValue()));
                }
                setHealth(in.getFloatOr("Health",getHealth()));
            }
        }
        refresh=true;
    }
    private SoundEvent sound(String action)
    {
        if(species().equals("dog")) return BuiltInRegistries.SOUND_EVENT.getValue(LFC.id("entity.dog."+action));
        var variant=SoundEvents.CAT_SOUNDS.get(CatSoundVariants.SoundSet.CLASSIC);var set=isBaby()?variant.babySounds():variant.adultSounds();
        return switch(action){case "ambient"->set.ambientSound().orElseThrow().value();case "hurt"->set.hurtSound().orElseThrow().value();case "death"->set.deathSound().orElseThrow().value();default->SoundEvents.CHICKEN_SOUNDS.get(net.minecraft.world.entity.animal.chicken.ChickenSoundVariants.SoundSet.CLASSIC).adultSounds().stepSound().orElseThrow().value();};
    }
    @Override protected SoundEvent getAmbientSound(){return sound("ambient");}
    @Override protected SoundEvent getHurtSound(DamageSource source){return sound("hurt");}
    @Override protected SoundEvent getDeathSound(){return sound("death");}
    @Override protected void playStepSound(BlockPos pos,BlockState state){playSound(sound("step"),.15f,1);}
}

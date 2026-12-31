/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.Shearable;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.cow.CowSoundVariants;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.pig.PigSoundVariants;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** TFC's calendar-based dairy mammals; legacy pregnancy and parental genes stay in entity NBT. */
final class HerdAnimal extends LivestockAnimal implements Shearable
{
    static final String[] NAMES = {"cow", "yak", "sheep", "alpaca", "goat", "pig", "musk_ox"};
    private static final EntityDataAccessor<Boolean> WOOL = SynchedEntityData.defineId(HerdAnimal.class, EntityDataSerializers.BOOLEAN);
    static final Map<String, EntityType<HerdAnimal>> TYPES = new LinkedHashMap<>();
    private long pregnant = -1, produced;
    private CompoundTag genes, legacyAttachments;
    private List<CompoundTag> legacyAttributes;

    static void register()
    {
        Registry.register(BuiltInRegistries.LOOT_CONDITION_TYPE, LFC.id("is_male"), HerdMaleCondition.CODEC);
        for (String name : NAMES)
        {
            var key = ResourceKey.<EntityType<?>>create(Registries.ENTITY_TYPE, LFC.id(name));
            var builder = EntityType.Builder.of(HerdAnimal::new, MobCategory.CREATURE);
            switch (name) {
                case "cow" -> builder.sized(.9f, 1.4f).eyeHeight(1.3f);
                case "yak" -> builder.sized(1.3f, 1.7f);
                case "sheep" -> builder.sized(.9f, 1.2f);
                case "alpaca" -> builder.sized(.9f, 1.9f);
                case "goat" -> builder.sized(.9f, 1.3f);
                case "pig" -> builder.sized(.9f, .9f);
                case "musk_ox" -> builder.sized(1.3f, 1.5f);
            }
            EntityType<HerdAnimal> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.clientTrackingRange(10).build(key));
            TYPES.put(name, type);
            FabricDefaultAttributeRegistry.register(type, (name.equals("goat") || name.equals("pig") ? Pig.createAttributes() : Cow.createAttributes()).add(Attributes.STEP_HEIGHT, 1));
            LFC.item("spawn_egg/" + name, p -> new SpawnEggItem(p.spawns(type)));
        }
    }
    HerdAnimal(EntityType<? extends HerdAnimal> type, Level level) { super(type, level); getNavigation().setCanFloat(true); }
    String species() { return BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath(); }
    @Override int adulthoodDays() { return switch (species()) { case "yak" -> 180; case "sheep" -> 56; case "alpaca" -> 98; case "goat" -> 96; case "pig" -> 80; case "musk_ox" -> 168; default -> 192; }; }
    @Override int elderlyUses() { return switch (species()) { case "yak" -> 230; case "sheep" -> 60; case "alpaca" -> 128; case "goat", "pig" -> 60; case "musk_ox" -> 160; default -> 128; }; }
    @Override boolean eatsRotten() { return species().equals("cow") || species().equals("goat") || species().equals("pig"); }
    int gestationDays() { return switch (species()) { case "yak" -> 64; case "sheep" -> 32; case "alpaca" -> 36; case "goat" -> 32; case "pig" -> 19; case "musk_ox" -> 64; default -> 58; }; }
    int childCount() { return (species().equals("yak") || species().equals("musk_ox")) ? 1 : species().equals("pig") ? 10 : 2; }
    private boolean wooly() { return species().equals("sheep") || species().equals("alpaca") || species().equals("musk_ox"); }
    private long productTicks() { return switch (species()) { case "sheep", "musk_ox" -> 96 * 1200L; case "alpaca" -> 120 * 1200L; case "goat" -> 72 * 1200L; default -> 24 * 1200L; }; }
    boolean hasWool() { return entityData.get(WOOL); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { super.defineSynchedData(builder); builder.define(WOOL, true); }
    @Override public boolean readyForShearing() { return wooly() && isAlive() && !isBaby() && !old() && familiarity() > .15f && hasWool(); }
    @Override public void shear(ServerLevel server, SoundSource source, ItemStack tool)
    {
        if (!readyForShearing()) return;
        produced = CalendarSystem.playerTicks(server); entityData.set(WOOL, false); uses++;
        server.playSound(null, this, SoundEvents.SHEEP_SHEAR, source);
        spawnAtLocation(server, new ItemStack(LFC.item("wool"), familiarity() > .99f ? 2 : 1));
    }
    @Override public boolean isFood(ItemStack stack) { return stack.is(TagKey.create(Registries.ITEM, LFC.id(species() + "_food"))); }
    @Override protected void registerGoals()
    {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 2));
        goalSelector.addGoal(2, new TemptGoal(this, 1, this::isFood, false));
        goalSelector.addGoal(3, new MateGoal());
        goalSelector.addGoal(4, new FollowAdultGoal());
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 1));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 6));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }
    @Override public AgeableMob getBreedOffspring(ServerLevel server, AgeableMob other)
    {
        if (other == this && !male()) return createBaby(server);
        if (other instanceof HerdAnimal father && other != this && getType() == father.getType() && !male() && father.male() && !fertilized)
        {
            fertilized = true; pregnant = CalendarSystem.now(server).totalDays();
            genes = new CompoundTag(); genes.putInt("size", geneticSize() + father.geneticSize()); genes.putBoolean("runt", random.nextInt(20) == 0);
            fed = father.fed = CalendarSystem.playerTicks(server) - DAY; father.uses += 5;
        }
        return null;
    }
    private HerdAnimal createBaby(ServerLevel server)
    {
        HerdAnimal child = TYPES.get(species()).create(server, EntitySpawnReason.BREEDING);
        if (child == null) return null;
        child.setMale(random.nextBoolean()); child.setBirthTick(CalendarSystem.playerTicks(server)); child.setBaby(true);
        child.setFamiliarity(familiarity() < .9f ? familiarity() / 2f : familiarity() * .9f);
        if (genes != null)
            child.setGeneticSize(genes.getBooleanOr("runt", false) ? 1 : (int)Math.floor(genes.getIntOr("size", 16) / 2.0 + random.nextInt(7) - 3));
        return child;
    }
    @Override public void tick()
    {
        super.tick();
        if (level() instanceof ServerLevel server && tickCount % 20 == 0)
        {
            birthIfDue(server, CalendarSystem.now(server).totalDays());
            if (wooly()) entityData.set(WOOL, produced <= 0 || CalendarSystem.playerTicks(server) >= produced + productTicks());
        }
    }
    boolean birthIfDue(ServerLevel server, long today)
    {
        if (!fertilized || pregnant <= 0 || today < pregnant + gestationDays()) return false;
        int count = 1 + random.nextInt(childCount()); boolean born = false;
        for (int i = 0; i < count; i++)
        {
            HerdAnimal baby = createBaby(server);
            if (baby != null) { baby.setPos(position()); born |= server.addFreshEntity(baby); }
        }
        if (born) { fertilized = false; pregnant = -1; genes = null; uses += 10; }
        return born;
    }
    @Override public InteractionResult mobInteract(Player player, InteractionHand hand)
    {
        ItemStack held = player.getItemInHand(hand);
        if (wooly() && held.is(Items.SHEARS))
        {
            if (level() instanceof ServerLevel server && readyForShearing())
            {
                shear(server, SoundSource.PLAYERS, held);
                held.hurtAndBreak(1, player, hand);
                return InteractionResult.SUCCESS_SERVER;
            }
            return InteractionResult.CONSUME;
        }
        if (!wooly() && !species().equals("pig") && !held.isEmpty())
        {
            var context = ContainerItemContext.forPlayerInteraction(player, hand);
            var storage = context.find(FluidStorage.ITEM);
            if (storage != null && !male() && !isBaby() && !old() && familiarity() > .15f && level() instanceof ServerLevel server && Math.max(0, productTicks() + produced - CalendarSystem.playerTicks(server)) == 0)
            {
                try (Transaction tx = Transaction.openOuter())
                {
                    long inserted = storage.insert(FluidVariant.of(Liquids.MILK), FluidConstants.BUCKET, tx);
                    if (inserted > 0) { tx.commit(); produced = CalendarSystem.playerTicks(server); uses++; playSound(SoundEvents.COW_MILK, 1, 1); return InteractionResult.SUCCESS; }
                }
            }
        }
        return super.mobInteract(player, hand);
    }
    @Override protected void addAdditionalSaveData(ValueOutput out)
    {
        super.addAdditionalSaveData(out); out.putLong("pregnant", pregnant); out.putLong("produced", produced);
        if (genes != null) out.store("genes", CompoundTag.CODEC, genes);
        if (legacyAttachments != null) out.store("neoforge:attachments", CompoundTag.CODEC, legacyAttachments);
        if (legacyAttributes != null) out.store("lfc:legacy_attributes", CompoundTag.CODEC.listOf(), legacyAttributes);
        out.putBoolean("lfc:herd_migrated", true);
    }
    @Override protected void readAdditionalSaveData(ValueInput in)
    {
        super.readAdditionalSaveData(in); pregnant = in.getLongOr("pregnant", -1); produced = in.getLongOr("produced", 0); genes = in.read("genes", CompoundTag.CODEC).orElse(null);
        legacyAttachments = in.read("neoforge:attachments", CompoundTag.CODEC).orElse(null);
        legacyAttributes = in.read("lfc:legacy_attributes", CompoundTag.CODEC.listOf()).orElse(null);
        if (!in.getBooleanOr("lfc:herd_migrated", false))
        {
            var attributes = in.read("attributes", CompoundTag.CODEC.listOf()).orElse(null);
            if (attributes != null)
            {
                legacyAttributes = attributes;
                for (CompoundTag attribute : attributes)
                {
                    net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> key = switch (attribute.getStringOr("id", "").replace("minecraft:generic.", "minecraft:")) {
                        case "minecraft:max_health" -> Attributes.MAX_HEALTH; case "minecraft:movement_speed" -> Attributes.MOVEMENT_SPEED;
                        case "minecraft:scale" -> Attributes.SCALE; case "minecraft:follow_range" -> Attributes.FOLLOW_RANGE;
                        case "minecraft:step_height" -> Attributes.STEP_HEIGHT; case "minecraft:knockback_resistance" -> Attributes.KNOCKBACK_RESISTANCE;
                        default -> null;
                    };
                    if (key != null && getAttribute(key) != null) getAttribute(key).setBaseValue(attribute.getDoubleOr("base", getAttribute(key).getBaseValue()));
                }
                setHealth(in.getFloatOr("Health", getHealth()));
            }
        }
        if (level() instanceof ServerLevel server && wooly()) entityData.set(WOOL, produced <= 0 || CalendarSystem.playerTicks(server) >= produced + productTicks());
    }
    private SoundEvent sound(String action)
    {
        if (species().equals("yak") || species().equals("alpaca") || species().equals("musk_ox")) return BuiltInRegistries.SOUND_EVENT.getValue(LFC.id("entity." + species() + "." + action));
        if (species().equals("goat")) return switch (action) { case "ambient" -> SoundEvents.GOAT_AMBIENT; case "death" -> SoundEvents.GOAT_DEATH; case "hurt" -> SoundEvents.GOAT_HURT; default -> SoundEvents.GOAT_STEP; };
        if (species().equals("pig"))
        {
            var variant = SoundEvents.PIG_SOUNDS.get(PigSoundVariants.SoundSet.CLASSIC);
            var sounds = isBaby() ? variant.babySounds() : variant.adultSounds();
            return switch (action) { case "ambient" -> sounds.ambientSound().orElseThrow().value(); case "death" -> sounds.deathSound().orElseThrow().value(); case "hurt" -> sounds.hurtSound().orElseThrow().value(); default -> sounds.stepSound().orElseThrow().value(); };
        }
        if (species().equals("sheep")) return switch (action) { case "ambient" -> SoundEvents.SHEEP_AMBIENT; case "death" -> SoundEvents.SHEEP_DEATH; case "hurt" -> SoundEvents.SHEEP_HURT; default -> SoundEvents.SHEEP_STEP; };
        var variant = SoundEvents.COW_SOUNDS.get(CowSoundVariants.SoundSet.CLASSIC);
        var sounds = variant;
        return switch (action) { case "ambient" -> sounds.ambientSound().orElseThrow().value(); case "death" -> sounds.deathSound().orElseThrow().value(); case "hurt" -> sounds.hurtSound().orElseThrow().value(); default -> sounds.stepSound().orElseThrow().value(); };
    }
    @Override protected SoundEvent getAmbientSound() { return sound("ambient"); }
    @Override protected SoundEvent getDeathSound() { return sound("death"); }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return sound("hurt"); }
    @Override protected void playStepSound(BlockPos pos, BlockState state) { playSound(sound("step"), .15f, 1); }
    private final class FollowAdultGoal extends Goal
    {
        private HerdAnimal adult; private int delay;
        FollowAdultGoal() { setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse()
        {
            if (!isBaby()) return false;
            adult = level().getEntitiesOfClass(HerdAnimal.class, getBoundingBox().inflate(16), a -> a.getType() == getType() && !a.isBaby()).stream().min(Comparator.comparingDouble(HerdAnimal.this::distanceToSqr)).orElse(null);
            return adult != null && distanceToSqr(adult) > 25;
        }
        @Override public boolean canContinueToUse() { return isBaby() && adult != null && adult.isAlive() && distanceToSqr(adult) > 9 && distanceToSqr(adult) < 256; }
        @Override public void tick() { if (--delay <= 0) { delay = 10; getNavigation().moveTo(adult, 1.25); } }
        @Override public void stop() { adult = null; getNavigation().stop(); }
    }
    private final class MateGoal extends Goal
    {
        private HerdAnimal mate; private int time;
        MateGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse()
        {
            if (!(level() instanceof ServerLevel server) || !male() || tickCount % 200 != 0 || !readyToMate(CalendarSystem.playerTicks(server))) return false;
            long now = CalendarSystem.playerTicks(server);
            mate = level().getEntitiesOfClass(HerdAnimal.class, getBoundingBox().inflate(8), a -> a.getType() == getType() && !a.male() && a.readyToMate(now) && a.pregnant <= 0).stream().min(Comparator.comparingDouble(HerdAnimal.this::distanceToSqr)).orElse(null);
            return mate != null;
        }
        @Override public boolean canContinueToUse() { return mate != null && mate.isAlive() && !mate.fertilized && time < 110; }
        @Override public void start() { time = 0; }
        @Override public void tick()
        {
            time++; getLookControl().setLookAt(mate); getNavigation().moveTo(mate, 1);
            if (time >= 60 && distanceToSqr(mate) < 9 && level() instanceof ServerLevel server)
            { mate.getBreedOffspring(server, HerdAnimal.this); long now = CalendarSystem.playerTicks(server); mate.mated = now; mated = now; mate = null; }
        }
        @Override public void stop() { mate = null; getNavigation().stop(); }
    }
}

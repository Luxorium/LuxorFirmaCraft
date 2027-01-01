/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.animals.AnimalConfig;
import net.dries007.tfc.fabric.config.animals.MammalConfig;
import net.dries007.tfc.fabric.config.animals.ProducingMammalConfig;
import net.dries007.tfc.fabric.config.TFCConfig;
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
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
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
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.cow.CowSoundVariants;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.pig.PigSoundVariants;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** TFC's calendar-based dairy mammals; legacy pregnancy and parental genes stay in entity NBT. */
final class HerdAnimal extends LivestockAnimal implements Shearable
{
    static final String[] NAMES = {"cow", "yak", "sheep", "alpaca", "goat", "pig", "musk_ox"};
    private static final EntityDataAccessor<Boolean> PRODUCT = SynchedEntityData.defineId(HerdAnimal.class, EntityDataSerializers.BOOLEAN);
    static final Map<String, EntityType<HerdAnimal>> TYPES = new LinkedHashMap<>();
    private static final TagKey<Item> SHEARS = TagKey.create(Registries.ITEM, Identifier.parse("c:tools/shear"));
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
    @Override String species() { return BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath(); }
    private ProducingMammalConfig production()
    {
        final var config = TFCConfig.server(level());
        return switch (species())
        {
            case "yak" -> config.yakConfig;
            case "sheep" -> config.sheepConfig;
            case "alpaca" -> config.alpacaConfig;
            case "goat" -> config.goatConfig;
            case "musk_ox" -> config.muskOxConfig;
            default -> config.cowConfig;
        };
    }
    private MammalConfig mammal()
    {
        return species().equals("pig") ? TFCConfig.server(level()).pigConfig : production().inner();
    }
    @Override AnimalConfig animalConfig() { return mammal().inner(); }
    float produceFamiliarity() { return production().produceFamiliarity().get().floatValue(); }
    int gestationDays() { return mammal().gestationDays().get(); }
    int childCount() { return mammal().childCount().get(); }
    private boolean wooly() { return species().equals("sheep") || species().equals("alpaca") || species().equals("musk_ox"); }
    private long productTicks() { return production().produceTicks().get(); }
    boolean hasWool() { return entityData.get(PRODUCT); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { super.defineSynchedData(builder); builder.define(PRODUCT, true); }
    @Override public boolean readyForShearing() { return wooly() && isAlive() && !isBaby() && !old() && familiarity() > produceFamiliarity() && hasWool(); }
    @Override public void shear(ServerLevel server, SoundSource source, ItemStack tool)
    {
        shear(server, source, tool, null);
    }

    private void shear(ServerLevel server, SoundSource source, ItemStack tool, Player player)
    {
        if (!readyForShearing()) return;
        produced = CalendarSystem.playerTicks(server);
        entityData.set(PRODUCT, false);
        server.playSound(null, this, SoundEvents.SHEEP_SHEAR, source);
        final var product = new AnimalProduct(AnimalProduct.Kind.WOOL, server, this, player, tool,
            new ItemStack(LFC.item("wool"), familiarity() > .99f ? 2 : 1));
        if (product.accepted()) uses = product.applyUses(uses);
        final ItemStack wool = product.item();
        if (!wool.isEmpty()) spawnAtLocation(server, wool);
    }
    @Override boolean isPregnantForDisplay() { return fertilized && pregnant > 0; }
    @Override boolean readyToMate(long now) { return pregnant <= 0 && super.readyToMate(now); }
    @Override void describe(Player player) { if (fertilized && !male()) player.sendOverlayMessage(Component.translatable("tfc.tooltip.animal.pregnant", getName())); }
    /** Whether the time since the last milk or wool has passed. Known on both sides, so a client does not use the bucket on what is behind the animal. */
    private void refreshProduct(long now) { entityData.set(PRODUCT, !species().equals("pig") && (wooly() && produced <= 0 || now >= produced + productTicks())); }
    private boolean milkable() { return !male() && !isBaby() && !old() && familiarity() > produceFamiliarity() && entityData.get(PRODUCT); }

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
        child.bornTo(this, CalendarSystem.playerTicks(server));
        if (genes != null)
            child.setGeneticSize(genes.getBooleanOr("runt", false) ? 1 : (int)Math.floor(genes.getIntOr("size", 16) / 2.0 + random.nextInt(7) - 3));
        return child;
    }
    @Override public void tick()
    {
        super.tick();
        if (level() instanceof ServerLevel server && server.getGameTime() % 20 == 0)
        {
            birthIfDue(server, CalendarSystem.now(server).totalDays());
            refreshProduct(CalendarSystem.playerTicks(server));
        }
    }
    boolean birthIfDue(ServerLevel server, long today)
    {
        if (!fertilized || pregnant <= 0 || today < pregnant + gestationDays()) return false;
        int count = net.minecraft.util.Mth.nextInt(random, 1, childCount()); boolean born = false;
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
        if (wooly() && held.is(SHEARS))
        {
            if (level() instanceof ServerLevel server && readyForShearing())
            {
                shear(server, SoundSource.PLAYERS, held, player);
                held.hurtAndBreak(1, player, hand);
                return InteractionResult.SUCCESS_SERVER;
            }
            return InteractionResult.CONSUME;
        }
        if (!wooly() && !species().equals("pig") && !held.isEmpty())
        {
            var storage = ContainerItemContext.forPlayerInteraction(player, hand).find(FluidStorage.ITEM);
            if (storage != null && !milkable())
            {
                if (level() instanceof ServerLevel)
                    player.sendOverlayMessage(Component.translatable("tfc.tooltip.animal." + (male() ? "male_milk" : old() ? "old" : isBaby() ? "young"
                        : familiarity() <= .15f ? "low_familiarity" : "no_milk"), getTypeName()));
            }
            else if (storage != null)
            {
                final var product = level() instanceof ServerLevel server
                    ? new AnimalProduct(AnimalProduct.Kind.MILK, server, this, player, held, ItemStack.EMPTY) : null;
                if (product != null && !product.accepted()) return InteractionResult.PASS;
                final var fluid = product == null ? FluidVariant.of(Liquids.MILK) : product.fluid();
                final long amount = product == null ? FluidConstants.BUCKET : product.amount();
                try (Transaction tx = Transaction.openOuter())
                {
                    if (storage.insert(fluid, amount, tx) <= 0) return InteractionResult.PASS;
                    if (product == null) return InteractionResult.SUCCESS;
                    tx.commit();
                }
                produced = CalendarSystem.playerTicks(product.level());
                refreshProduct(produced);
                uses = product.applyUses(uses);
                playSound(SoundEvents.COW_MILK, 1, 1);
                return InteractionResult.SUCCESS;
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
        if (level() instanceof ServerLevel server) refreshProduct(CalendarSystem.playerTicks(server));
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
}

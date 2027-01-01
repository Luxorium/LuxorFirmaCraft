/* Adapted from TFC Pest, PestAi, PestFeastBehavior and Helpers.tickInfestation, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Small animals drawn to smelly food stores, which they steal from and eat. */
final class PestAnimal extends WildPrey
{
    static final String[] NAMES = {"rat", "lemming", "mongoose", "jerboa"};
    static final Map<String, EntityType<PestAnimal>> TYPES = new LinkedHashMap<>();
    static final TagKey<Item> FOODS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "foods"));
    private static final EntityDataAccessor<Boolean> CLIMBING = SynchedEntityData.defineId(PestAnimal.class, EntityDataSerializers.BOOLEAN);
    static final int DRAG_TIME = 200, EAT_TIME = 200;
    final AnimationState sniffing = new AnimationState(), searching = new AnimationState(), eating = new AnimationState(), dragging = new AnimationState(), walking = new AnimationState();
    private int dragTicks = -1, patience;

    static void register()
    {
        for (String name : NAMES)
        {
            var key = ResourceKey.<EntityType<?>>create(Registries.ENTITY_TYPE, LFC.id(name));
            var builder = EntityType.Builder.of(PestAnimal::new, MobCategory.CREATURE).clientTrackingRange(8);
            switch (name) {
                case "mongoose" -> builder.sized(.6f, .4f).eyeHeight(.23f);
                case "jerboa" -> builder.sized(.4f, .4f).eyeHeight(.23f);
                default -> builder.sized(.4f, .3f).eyeHeight(.13f);
            }
            var type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
            TYPES.put(name, type);
            FabricDefaultAttributeRegistry.register(type, Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 8).add(Attributes.MOVEMENT_SPEED, .3f));
            LFC.item("spawn_egg/" + name, p -> new SpawnEggItem(p.spawns(type)));
        }
    }

    PestAnimal(EntityType<? extends PestAnimal> type, Level level)
    {
        super(type, level);
        moveControl = new MoveControl<PestAnimal>(this) { @Override public void tick() { if (canMove()) super.tick(); } };
    }
    boolean canMove() { return dragTicks == -1 || dragTicks > DRAG_TIME + EAT_TIME; }
    void smell(GlobalPos pos) { getBrain().setMemory(TFCBrain.SMELLY_POS, pos); patience = 100; }
    GlobalPos smelled() { return getBrain().getMemory(TFCBrain.SMELLY_POS).orElse(null); }
    @Override protected PathNavigation createNavigation(Level level) { return new WallClimberNavigation(this, level); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { super.defineSynchedData(builder); builder.define(CLIMBING, false); }
    boolean climbing() { return entityData.get(CLIMBING); }
    @Override public boolean onClimbable() { return climbing(); }
    @Override public boolean removeWhenFarAway(double distance) { return !isPersistenceRequired(); }
    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, SpawnGroupData group)
    {
        SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, group);
        if (random.nextInt(1000) == 0) setCustomName(Component.literal("Pak"));
        if (random.nextFloat() < .2f) setBaby(true);
        return result;
    }
    @Override protected void addAdditionalSaveData(ValueOutput out) { super.addAdditionalSaveData(out); if (smelled() != null) out.store("lfc:smelled", GlobalPos.CODEC, smelled()); }
    @Override protected void readAdditionalSaveData(ValueInput in)
    {
        super.readAdditionalSaveData(in);
        in.read("lfc:smelled", GlobalPos.CODEC).or(() -> in.childOrEmpty("Brain").childOrEmpty("memories").childOrEmpty("tfc:smelly_pos").read("value", GlobalPos.CODEC)).ifPresent(this::smell);
    }

    @Override protected void customServerAiStep(ServerLevel level) { super.customServerAiStep(level); seekFood(level); }
    void seekFood(ServerLevel level)
    {
        final GlobalPos smelled = smelled();
        if (smelled == null || !getMainHandItem().isEmpty() || isPassenger() || getBrain().hasMemoryValue(MemoryModuleType.AVOID_TARGET)) return;
        if (!smelled.dimension().equals(level.dimension()) || level.getBlockEntity(smelled.pos()) == null) return;
        if (level.getBlockEntity(blockPosition()) != null) { steal(level); getBrain().eraseMemory(MemoryModuleType.WALK_TARGET); }
        else if (--patience <= 0) patience = 100; // Pause, so an unreachable store does not freeze the animal
        else if (patience % 20 == 0 && patience > 20) BehaviorUtils.setWalkAndLookTargetMemories(this, smelled.pos(), 1f, 1);
    }
    private void steal(ServerLevel level)
    {
        final BlockPos pos = blockPosition();
        final Storage<ItemVariant> storage = ItemStorage.SIDED.find(level, pos, null);
        if (storage != null) for (StorageView<ItemVariant> view : storage)
        {
            if (view.isResourceBlank() || !view.getResource().toStack().is(FOODS)) continue;
            final ItemVariant food = view.getResource();
            try (Transaction transaction = Transaction.openOuter())
            {
                if (view.extract(food, 1, transaction) != 1) continue;
                transaction.commit();
            }
            setItemSlot(EquipmentSlot.MAINHAND, food.toStack(1));
            for (int i = 1; i < 6; i++) tickInfestation(level, pos, i, null); // The infestation is getting worse
            return;
        }
        getBrain().eraseMemory(TFCBrain.SMELLY_POS);
    }

    @Override public void tick()
    {
        final ItemStack held = getMainHandItem(); final boolean client = level().isClientSide();
        if (!held.isEmpty() || eating.isStarted())
        {
            dragTicks++;
            if (dragTicks < DRAG_TIME) { if (client) dragging.startIfStopped(tickCount); }
            else
            {
                if (client)
                {
                    dragging.stop(); eating.startIfStopped(tickCount);
                    if (!held.isEmpty()) level().addParticle(new ItemParticleOption(ParticleTypes.ITEM, net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(held)), getX(), getEyeY(), getZ(), random.nextFloat() - random.nextFloat(), -random.nextFloat(), random.nextFloat() - random.nextFloat());
                    if (random.nextInt(20) == 0) localSound(SoundEvents.GENERIC_EAT.value());
                }
                if (dragTicks > DRAG_TIME + EAT_TIME)
                {
                    setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY); if (client) eating.stop();
                    playSound(SoundEvents.PLAYER_BURP, getSoundVolume(), getVoicePitch());
                }
            }
        }
        else dragTicks = -1;
        if (client)
        {
            final boolean moving = onGround() && getDeltaMovement().horizontalDistanceSqr() > 1e-6 && !isInWater();
            walking.animateWhen(moving, tickCount);
            if (dragTicks == -1 && !moving && random.nextInt(20) == 0) { (random.nextBoolean() ? sniffing : searching).startIfStopped(tickCount); localSound(SoundEvents.FOX_SNIFF); }
        }
        super.tick();
        if (!client)
        {
            entityData.set(CLIMBING, horizontalCollision);
            if (tickCount > 20 * 60 * 3 && random.nextInt(500) == 0 && !isPersistenceRequired()) discard();
        }
    }
    private void localSound(SoundEvent sound) { if (!isSilent()) level().playLocalSound(getX(), getY(), getZ(), sound, getSoundSource(), getSoundVolume(), getVoicePitch(), false); }
    @Override SoundEvent sound(String action) { return BuiltInRegistries.SOUND_EVENT.getValue(LFC.id("entity.rat." + action)); }

    /** Counts at most five stacks of food, then may draw a pest to the store. */
    static void opened(ServerLevel level, BlockPos pos, Iterable<ItemStack> contents, Player player)
    {
        if (!TFCConfig.SERVER.enableInfestations.get()) return;
        int food = 0;
        for (ItemStack stack : contents) if (stack.is(FOODS) && ++food == 5) break;
        tickInfestation(level, pos, food, player);
    }
    static void tickInfestation(ServerLevel level, BlockPos pos, int infestation, Player player)
    {
        infestation = Math.clamp(infestation, 0, 5);
        if (infestation == 0 || level.getRandom().nextInt(120 - 20 * infestation) != 0) return;
        final int nearby = level.getEntitiesOfClass(PestAnimal.class, new AABB(pos).inflate(40)).size();
        if (level.getRandom().nextFloat() > 1f - Math.clamp(nearby / 8f, 0f, 1f)) return;
        if (attract(level, pos) != null && player != null) player.sendOverlayMessage(Component.translatable("tfc.tooltip.infestation"));
    }
    static PestAnimal attract(ServerLevel level, BlockPos pos)
    {
        final var choices = BuiltInRegistries.ENTITY_TYPE.get(TagKey.create(Registries.ENTITY_TYPE, LFC.id(tag(level, pos)))).flatMap(set -> set.getRandomElement(level.getRandom()));
        if (choices.isEmpty() || !(choices.get().value().create(level, EntitySpawnReason.EVENT) instanceof PestAnimal pest)) return null;
        pest.setPos(pos.getX(), pos.getY(), pos.getZ());
        final Vec3 from = LandRandomPos.getPos(pest, 15, 5);
        if (from == null) return null;
        pest.setPos(from);
        pest.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(from)), EntitySpawnReason.EVENT, null);
        if (!level.addFreshEntity(pest)) return null;
        pest.smell(GlobalPos.of(level.dimension(), pos.immutable()));
        return pest;
    }
    /** Climate-specific pests, with a 30% chance outside the cold to skip straight to rats. */
    private static String tag(ServerLevel level, BlockPos pos)
    {
        final var fallback = Geology.region(level).environment(pos.getX(), pos.getZ());
        final var climate = GeneratedChunkData.loaded(level, pos.getX(), pos.getZ(), fallback).orElse(fallback);
        final float u = (pos.getX() & 15) / 16f, v = (pos.getZ() & 15) / 16f;
        return tag(climate.temperature().getValue(u, v), climate.rainfall().getValue(u, v), level.getRandom().nextFloat());
    }
    static String tag(float temperature, float rainfall, float roll)
    {
        if (temperature <= -12) return "no_pests";
        if (temperature < -3) return "cold_pests";
        if (roll <= .7f)
        {
            if (rainfall < 160) return "desert_pests";
            if (temperature > 12) return "tropical_pests";
        }
        return "universal_pests";
    }
}

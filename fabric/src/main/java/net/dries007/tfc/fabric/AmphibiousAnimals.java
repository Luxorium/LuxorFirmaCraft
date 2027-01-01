/* Adapted from TFC AmphibiousAnimal, TFCTurtle, LeopardSeal and their AI, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.GlobalPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.level.pathfinder.AmphibiousNodeEvaluator;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Turtles that play dead when hurt, leopard seals that flee, and the shared parts of penguins. All hunt small fish and stay near home. */
class AmphibiousAnimals extends AgeableMob
{
    static final String[] NAMES = {"turtle", "pond_turtle", "leopard_seal"};
    static final Map<String, EntityType<AmphibiousAnimals>> TYPES = new LinkedHashMap<>();
    static final int PLAY_DEAD_TIME = 200;
    private static final EntityDataAccessor<Boolean> PLAYING_DEAD = SynchedEntityData.defineId(AmphibiousAnimals.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> MALE = SynchedEntityData.defineId(AmphibiousAnimals.class, EntityDataSerializers.BOOLEAN);
    final AnimationState hiding = new AnimationState();

    static void register()
    {
        for (String name : NAMES)
        {
            final boolean seal = name.equals("leopard_seal");
            var key = ResourceKey.<EntityType<?>>create(Registries.ENTITY_TYPE, LFC.id(name));
            var builder = EntityType.Builder.of(AmphibiousAnimals::new, MobCategory.CREATURE).clientTrackingRange(10);
            if (seal) builder.sized(1.2f, .7f); else builder.sized(name.equals("turtle") ? .8f : .6f, .3f);
            var type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key)); TYPES.put(name, type);
            FabricDefaultAttributeRegistry.register(type, Mob.createMobAttributes().add(Attributes.MAX_HEALTH, seal ? 24 : 14).add(Attributes.MOVEMENT_SPEED, 1)
                .add(Attributes.ATTACK_DAMAGE, seal ? 6 : 2).add(Attributes.TEMPT_RANGE, 10).add(Attributes.STEP_HEIGHT, 1));
            LFC.item("spawn_egg/" + name, p -> new SpawnEggItem(p.spawns(type)));
        }
    }
    AmphibiousAnimals(EntityType<? extends AmphibiousAnimals> type, Level level)
    {
        super(type, level); setPathfindingMalus(PathType.WALKABLE, 0); setPathfindingMalus(PathType.WATER, 0);
        moveControl = new AmphibiousMoveControl(this, this::playingDead); lookControl = new SmoothSwimmingLookControl(this, 20);
    }
    boolean seal() { return getType() == TYPES.get("leopard_seal"); }
    boolean playingDead() { return entityData.get(PLAYING_DEAD); }
    boolean male() { return entityData.get(MALE); }
    boolean isFood(ItemStack stack) { return stack.is(VanillaWildlife.item(seal() ? "seal_food" : "turtle_food")); }
    /** Turtles are shielded while they play dead, penguins only lie still. */
    boolean armored() { return !seal(); }
    BlockPos home() { return getBrain().getMemory(MemoryModuleType.HOME).filter(home -> home.dimension().equals(level().dimension())).map(GlobalPos::pos).orElse(blockPosition()); }
    @Override protected Brain<AmphibiousAnimals> makeBrain(Brain.Packed packed) { return AmphibianBrain.make(this, packed); }
    @SuppressWarnings("unchecked") @Override public Brain<AmphibiousAnimals> getBrain() { return (Brain<AmphibiousAnimals>) super.getBrain(); }
    @Override protected void customServerAiStep(ServerLevel level)
    {
        super.customServerAiStep(level);
        AmphibianBrain.tick(this, level);
        final boolean dead = getBrain().getMemory(MemoryModuleType.PLAY_DEAD_TICKS).orElse(0) > 0;
        if (!isInWater() || !dead) entityData.set(PLAYING_DEAD, dead);
    }
    @Override protected PathNavigation createNavigation(Level level) { return new AmphibiousNavigation(this, level); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { super.defineSynchedData(builder); builder.define(PLAYING_DEAD, false); builder.define(MALE, true); }
    @Override public boolean canBeLeashed() { return true; }
    @Override public boolean isPushedByFluid() { return false; }
    @Override public boolean canBreatheUnderwater() { return true; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public boolean canAgeUp() { return false; }
    @Override public float getAgeScale() { return isBaby() ? .7f : 1; }
    @Override public boolean checkSpawnObstruction(LevelReader level) { return level.isUnobstructed(this); }
    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) { return TYPES.get(BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath()).create(level, EntitySpawnReason.BREEDING); }
    @Override public float getWalkTargetValue(BlockPos pos, LevelReader level) { return level.getBlockState(pos.below()).is(BlockTags.SAND) ? 10 : 0; }
    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, SpawnGroupData group)
    {
        getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.getLevel().dimension(), blockPosition())); SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, group);
        entityData.set(MALE, random.nextBoolean()); setBaby(random.nextFloat() < .1f); return result;
    }
    @Override protected void addAdditionalSaveData(ValueOutput out)
    {
        super.addAdditionalSaveData(out); out.putBoolean("male", male()); out.putBoolean("baby", isBaby());
    }
    @Override protected void readAdditionalSaveData(ValueInput in)
    {
        super.readAdditionalSaveData(in); entityData.set(MALE, in.getBooleanOr("male", true)); setBaby(in.getBooleanOr("baby", isBaby()));
        // Alphas before 7.4 stored these three outside of the brain.
        final Brain<AmphibiousAnimals> brain = getBrain();
        in.getInt("lfc:play_dead").filter(ticks -> ticks > 0 && !seal()).ifPresent(ticks -> brain.setMemory(MemoryModuleType.PLAY_DEAD_TICKS, ticks));
        in.getInt("lfc:hunted").filter(ticks -> ticks > 0).ifPresent(ticks -> brain.setMemoryWithExpiry(MemoryModuleType.HUNTED_RECENTLY, true, ticks));
        in.read("lfc:home", GlobalPos.CODEC).ifPresent(home -> brain.setMemory(MemoryModuleType.HOME, home));
        entityData.set(PLAYING_DEAD, brain.getMemory(MemoryModuleType.PLAY_DEAD_TICKS).orElse(0) > 0);
    }
    @Override public void tick()
    {
        if (level().isClientSide()) hiding.animateWhen(playingDead(), tickCount);
        super.tick();
        if (level().isClientSide()) return;
        if (level().getGameTime() % 4000 == 0 && random.nextInt(2000) == 0) setBaby(false);
    }
    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount)
    {
        boolean hurt = super.hurtServer(level, source, amount);
        if (!seal() && getHealth() > 0 && amount > .5f && !playingDead()) getBrain().setMemory(MemoryModuleType.PLAY_DEAD_TICKS, PLAY_DEAD_TIME);
        return hurt;
    }
    @Override public boolean doHurtTarget(ServerLevel level, Entity target) { boolean hurt = super.doHurtTarget(level, target); if (!target.isAlive()) getBrain().setMemoryWithExpiry(MemoryModuleType.HUNTED_RECENTLY, true, 1000); return hurt; }
    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand)
    {
        ItemStack held = player.getItemInHand(hand);
        if (!isFood(held) || !VanillaWildlife.fresh(this, held) || getHealth() >= getMaxHealth()) return super.mobInteract(player, hand);
        if (!level().isClientSide()) { heal(1); held.consume(1, player); }
        return InteractionResult.SUCCESS;
    }
    @Override public void travel(Vec3 input) { super.travel(playingDead() ? new Vec3(0, Math.min(input.y, 0), 0) : input); }
    @Override protected void travelInWater(Vec3 input, double gravity, boolean falling, double oldY) { moveRelative(getSpeed(), input); move(MoverType.SELF, getDeltaMovement()); setDeltaMovement(getDeltaMovement().scale(.9)); }

    private SoundEvent own(String action) { return BuiltInRegistries.SOUND_EVENT.getValue(LFC.id("entity.seal." + action)); }
    @Override public int getAmbientSoundInterval() { return seal() ? super.getAmbientSoundInterval() : 200; }
    @Override public void playAmbientSound() { if (seal() ? !isInWater() : !playingDead()) super.playAmbientSound(); }
    @Override protected SoundEvent getAmbientSound() { return seal() ? own("ambient") : !isInWater() && onGround() && !isBaby() ? SoundEvents.TURTLE_AMBIENT_LAND : null; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return seal() ? own("hurt") : isBaby() ? SoundEvents.TURTLE_HURT_BABY : SoundEvents.TURTLE_HURT; }
    @Override protected SoundEvent getDeathSound() { return seal() ? own("death") : isBaby() ? SoundEvents.TURTLE_DEATH_BABY : SoundEvents.TURTLE_DEATH; }
    @Override protected SoundEvent getSwimSound() { return seal() ? super.getSwimSound() : SoundEvents.TURTLE_SWIM; }
    @Override protected void playSwimSound(float volume) { super.playSwimSound(seal() ? volume : volume * 1.5f); }
    @Override protected void playStepSound(BlockPos pos, BlockState state) { playSound(seal() ? own("step") : isBaby() ? SoundEvents.TURTLE_SHAMBLE_BABY : SoundEvents.TURTLE_SHAMBLE, .15f, 1); }

    private static final class AmphibiousNavigation extends WaterBoundPathNavigation
    {
        AmphibiousNavigation(Mob mob, Level level) { super(mob, level); }
        @Override protected PathFinder createPathFinder(int distance) { nodeEvaluator = new AmphibiousNodeEvaluator(false); return new PathFinder(nodeEvaluator, distance); }
        @Override protected boolean canUpdatePath() { return true; }
        @Override public boolean isStableDestination(BlockPos pos) { return !level.getBlockState(pos.below()).isAir(); }
    }
}

/* Adapted from TFC AmphibiousAnimal, TFCTurtle, LeopardSeal and their AI, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.GlobalPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Turtles that play dead when hurt, and leopard seals that flee. All hunt small fish and stay near home. */
final class AmphibiousAnimals extends AgeableMob
{
    static final String[] NAMES = {"turtle", "pond_turtle", "leopard_seal"};
    static final Map<String, EntityType<AmphibiousAnimals>> TYPES = new LinkedHashMap<>();
    static final int PLAY_DEAD_TIME = 200;
    private static final TagKey<EntityType<?>> SMALL_FISH = TagKey.create(Registries.ENTITY_TYPE, LFC.id("small_fish"));
    private static final EntityDataAccessor<Boolean> PLAYING_DEAD = SynchedEntityData.defineId(AmphibiousAnimals.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> MALE = SynchedEntityData.defineId(AmphibiousAnimals.class, EntityDataSerializers.BOOLEAN);
    final AnimationState hiding = new AnimationState();
    private GlobalPos home;
    private int deadTicks, huntedTicks, fleeTicks;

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
    BlockPos home() { return home == null || !home.dimension().equals(level().dimension()) ? blockPosition() : home.pos(); }
    @Override protected PathNavigation createNavigation(Level level) { return new AmphibiousPathNavigation(this, level); }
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
        home = GlobalPos.of(level.getLevel().dimension(), blockPosition()); SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, group);
        entityData.set(MALE, random.nextBoolean()); setBaby(random.nextFloat() < .1f); return result;
    }
    @Override protected void addAdditionalSaveData(ValueOutput out)
    {
        super.addAdditionalSaveData(out); out.putBoolean("male", male()); out.putBoolean("baby", isBaby()); out.putInt("lfc:play_dead", deadTicks); out.putInt("lfc:hunted", huntedTicks);
        if (home != null) out.store("lfc:home", GlobalPos.CODEC, home);
    }
    @Override protected void readAdditionalSaveData(ValueInput in)
    {
        super.readAdditionalSaveData(in); entityData.set(MALE, in.getBooleanOr("male", true)); setBaby(in.getBooleanOr("baby", isBaby()));
        ValueInput memories = in.childOrEmpty("Brain").childOrEmpty("memories");
        deadTicks = in.getIntOr("lfc:play_dead", memories.childOrEmpty("minecraft:play_dead_ticks").getIntOr("value", 0)); huntedTicks = in.getIntOr("lfc:hunted", 0);
        home = in.read("lfc:home", GlobalPos.CODEC).or(() -> memories.childOrEmpty("minecraft:home").read("value", GlobalPos.CODEC)).orElse(null);
        entityData.set(PLAYING_DEAD, deadTicks > 0);
    }
    @Override protected void registerGoals()
    {
        goalSelector.addGoal(1, new AvoidEntityGoal<>(this, LivingEntity.class, 16, 1, 1, e -> fleeTicks > 0 && e == getLastHurtByMob()));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1, true) { @Override public boolean canUse() { return !playingDead() && super.canUse(); } });
        goalSelector.addGoal(3, new TemptGoal(this, 1, this::isFood, false));
        goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 1));
        goalSelector.addGoal(5, new RandomSwimmingGoal(this, 1, 60) { @Override public boolean canUse() { return isInWater() && super.canUse(); } });
        goalSelector.addGoal(5, new RandomStrollGoal(this, 1) { @Override public boolean canUse() { return !isInWater() && super.canUse(); } });
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8));
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false, (prey, level) -> huntedTicks == 0 && fleeTicks == 0 && !playingDead() && prey.getType().builtInRegistryHolder().is(SMALL_FISH)));
    }
    @Override public void tick()
    {
        if (level().isClientSide()) hiding.animateWhen(playingDead(), tickCount);
        super.tick();
        if (level().isClientSide()) return;
        if (huntedTicks > 0) huntedTicks--; if (fleeTicks > 0) fleeTicks--;
        if (level().getGameTime() % 4000 == 0 && random.nextInt(2000) == 0) setBaby(false);
        if (deadTicks > 0) { deadTicks--; setTarget(null); getNavigation().stop(); }
        entityData.set(PLAYING_DEAD, deadTicks > 0);
        if (home != null && home.dimension().equals(level().dimension())) setHomeTo(home.pos(), 24);
        final boolean water = isInWater();
        getNavigation().setSpeedModifier(fleeTicks > 0 ? water ? .8 : .2 : getTarget() != null ? water ? .6 : .17 : water ? .5 : .15);
    }
    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount)
    {
        boolean hurt = super.hurtServer(level, source, amount);
        if (getHealth() <= 0) return hurt;
        if (seal()) { if (hurt && source.getEntity() instanceof LivingEntity) fleeTicks = 200; }
        else if (amount > .5f && deadTicks == 0)
        {
            deadTicks = PLAY_DEAD_TIME; entityData.set(PLAYING_DEAD, true);
            addEffect(new MobEffectInstance(MobEffects.REGENERATION, PLAY_DEAD_TIME, 0)); addEffect(new MobEffectInstance(MobEffects.RESISTANCE, PLAY_DEAD_TIME, 2));
        }
        return hurt;
    }
    @Override public boolean doHurtTarget(ServerLevel level, Entity target) { boolean hurt = super.doHurtTarget(level, target); if (!target.isAlive()) huntedTicks = 1000; return hurt; }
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
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

class WildPrey extends AgeableMob
{
    static final String[] NAMES = {"deer", "caribou", "bongo", "gazelle", "grouse", "pheasant", "turkey", "peafowl", "boar", "moose", "wildebeest"};
    static final Map<String, EntityType<WildPrey>> TYPES = new LinkedHashMap<>();
    private static final EntityDataAccessor<Boolean> MALE = SynchedEntityData.defineId(WildPrey.class, EntityDataSerializers.BOOLEAN);
    private static final TagKey<EntityType<?>> PREDATORS = TagKey.create(Registries.ENTITY_TYPE, LFC.id("land_predators"));
    private static final TagKey<EntityType<?>> RAMMERS = TagKey.create(Registries.ENTITY_TYPE, LFC.id("ramming_animals"));
    private static final TagKey<EntityType<?>> LEASHABLE = TagKey.create(Registries.ENTITY_TYPE, LFC.id("leashable_wild_animals"));
    private static final EntityDataAccessor<Integer> TELEGRAPH = SynchedEntityData.defineId(WildPrey.class, EntityDataSerializers.INT);
    float ramDamage = 1f;
    final net.minecraft.world.entity.AnimationState attackingAnimation = new net.minecraft.world.entity.AnimationState();
    private long plucked = Long.MIN_VALUE;
    private String spawnType;
    float flap, oldFlap, flapSpeed, oldFlapSpeed, flapping = 1;

    static void register()
    {
        for (String name : NAMES)
        {
            var key = ResourceKey.<EntityType<?>>create(Registries.ENTITY_TYPE, LFC.id(name));
            boolean bird = bird(name), largeBird = name.equals("turkey") || name.equals("peafowl");
            float width = bird ? largeBird ? .5f : .4f : name.equals("moose") ? 1.8f : name.equals("boar") ? .9f : 1f;
            float height = bird ? largeBird ? .8f : .7f : name.equals("moose") ? 2.2f : name.equals("boar") ? .9f : name.equals("wildebeest") ? 1.4f : 1.3f;
            var builder = EntityType.Builder.of(WildPrey::new, MobCategory.CREATURE).sized(width, height).clientTrackingRange(10);
            if (bird && !name.equals("grouse")) builder.eyeHeight(.644f);
            EntityType<WildPrey> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
            TYPES.put(name, type);
            FabricDefaultAttributeRegistry.register(type, bird ? Chicken.createAttributes().add(Attributes.STEP_HEIGHT, 1.5)
                : isRamming(name) ? Mob.createMobAttributes().add(Attributes.MAX_HEALTH, name.equals("moose") ? 40 : name.equals("wildebeest") ? 30 : 20)
                    .add(Attributes.MOVEMENT_SPEED, name.equals("moose") ? .12f : .16f).add(Attributes.ATTACK_DAMAGE, 6)
                    .add(Attributes.KNOCKBACK_RESISTANCE, name.equals("moose") ? 1 : name.equals("wildebeest") ? .9 : .8).add(Attributes.STEP_HEIGHT, 1)
                : Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 10).add(Attributes.MOVEMENT_SPEED, .3f).add(Attributes.STEP_HEIGHT, 1));
            LFC.item("spawn_egg/" + name, properties -> new SpawnEggItem(properties.spawns(type)));
        }
    }
    WildPrey(EntityType<? extends WildPrey> type, Level level)
    {
        super(type, level); getNavigation().setCanFloat(true);
        setPathfindingMalus(PathType.POWDER_SNOW, -1); setPathfindingMalus(PathType.ON_TOP_OF_POWDER_SNOW, -1);
        setPathfindingMalus(PathType.FIRE_IN_NEIGHBOR, 16); setPathfindingMalus(PathType.FIRE, -1);
    }
    String species() { return BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath(); }
    static boolean bird(String species) { return species.equals("grouse") || species.equals("pheasant") || species.equals("turkey") || species.equals("peafowl"); }
    boolean winged() { return bird(species()); }
    static boolean isRamming(String name) { return name.equals("boar") || name.equals("moose") || name.equals("wildebeest") || name.equals("bison"); }
    boolean ramming() { return isRamming(species()); }
    double rammingReach() { return species().equals("moose") || species().equals("bison") ? .75 : .1; }
    int telegraph() { return entityData.get(TELEGRAPH); }
    void setTelegraph(int ticks) { entityData.set(TELEGRAPH, ticks); }
    SoundEvent soundId(String name) { return BuiltInRegistries.SOUND_EVENT.getValue(LFC.id(name)); }
    boolean male() { return entityData.get(MALE); }
    void setMale(boolean value) { entityData.set(MALE, value); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { super.defineSynchedData(builder); builder.define(MALE, true); builder.define(TELEGRAPH, 0); }
    @Override public float getWalkTargetValue(BlockPos pos, net.minecraft.world.level.LevelReader level)
    { return level.getBlockState(pos.below()).is(VanillaWildlife.block("bush_plantable_on")) ? 10 : level.getPathfindingCostFromLightLevels(pos) - .5f; }
    @Override public boolean canAgeUp() { return false; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public boolean canBeLeashed() { return getType().builtInRegistryHolder().is(LEASHABLE); }
    @Override public float getAgeScale() { return isBaby() ? .7f : 1f; }
    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, SpawnGroupData group)
    {
        SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, group);
        setMale(random.nextBoolean()); setBaby(random.nextFloat() < .1f);
        if (ramming()) getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.RAM_COOLDOWN_TICKS,
            male() ? 600 + random.nextInt(401) : 1000 + random.nextInt(601));
        return result;
    }
    @Override protected void addAdditionalSaveData(ValueOutput out)
    {
        super.addAdditionalSaveData(out); out.putBoolean("male", male()); out.putBoolean("baby", isBaby());
        if (winged()) out.putLong("plucked", plucked);
        if (spawnType != null) out.putString("neoforge:spawn_type", spawnType);
    }
    @Override protected void readAdditionalSaveData(ValueInput in)
    {
        super.readAdditionalSaveData(in); setMale(in.getBooleanOr("male", true)); setBaby(in.getBooleanOr("baby", isBaby()));
        plucked = in.getLongOr("plucked", Long.MIN_VALUE); spawnType = in.getString("neoforge:spawn_type").orElse(null);
        if (ramming() && !getBrain().hasMemoryValue(net.minecraft.world.entity.ai.memory.MemoryModuleType.RAM_COOLDOWN_TICKS))
        {
            int oldCooldown = in.childOrEmpty("Brain").childOrEmpty("memories").childOrEmpty("minecraft:ram_cooldown_ticks").getIntOr("value", -1);
            if (oldCooldown >= 0) getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.RAM_COOLDOWN_TICKS, oldCooldown);
        }
    }
    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) { return TYPES.get(species()).create(level, EntitySpawnReason.BREEDING); }
    @Override public void tick()
    {
        super.tick();
        if (level() instanceof ServerLevel && isBaby() && level().getGameTime() % 4000 == 0 && random.nextInt(2000) == 0) setBaby(false);
    }
    @Override public void handleEntityEvent(byte id)
    {
        if (id == 4 && ramming()) attackingAnimation.start(tickCount);
        else super.handleEntityEvent(id);
    }
    @Override public void aiStep()
    {
        super.aiStep(); if (!winged()) return;
        oldFlap = flap; oldFlapSpeed = flapSpeed; flapSpeed = Math.clamp(flapSpeed + (onGround() ? -1f : 4f) * .3f, 0f, 1f);
        if (isPassenger()) flapSpeed = 0;
        if (!onGround() && flapping < 1f) flapping = 1f;
        flapping *= .9f; Vec3 motion = getDeltaMovement();
        if (!onGround() && motion.y < 0) setDeltaMovement(motion.multiply(1, .6, 1));
        flap += flapping * 2;
    }
    @Override public boolean causeFallDamage(double distance, float multiplier, DamageSource source)
    { return !winged() && super.causeFallDamage(distance, multiplier, source); }
    @Override protected net.minecraft.world.entity.ai.Brain<WildPrey> makeBrain(net.minecraft.world.entity.ai.Brain.Packed packed)
    { return WildPreyBrain.make(this, packed); }
    @Override @SuppressWarnings("unchecked") public net.minecraft.world.entity.ai.Brain<WildPrey> getBrain()
    { return (net.minecraft.world.entity.ai.Brain<WildPrey>)super.getBrain(); }
    @Override protected void customServerAiStep(ServerLevel level)
    { super.customServerAiStep(level); WildPreyBrain.tick(this, level); }
    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount)
    {
        boolean hurt = super.hurtServer(level, source, amount);
        if (hurt && source.getEntity() instanceof LivingEntity attacker)
        {
            if (ramming()) getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
            else WildPreyBrain.hurt(this, attacker);
        }
        return hurt;
    }
    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand)
    {
        if (winged() && hand == InteractionHand.MAIN_HAND && player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty() && level() instanceof ServerLevel server)
        {
            long now = CalendarSystem.playerTicks(server);
            if (getHealth() / getMaxHealth() <= .15001f || (plucked > 0 && now < plucked + 1000))
            {
                final long wait = plucked + 1000 - now;
                player.sendOverlayMessage(plucked > 0 && wait > 0 ? net.minecraft.network.chat.Component.translatable("tfc.tooltip.animal.cannot_pluck",
                    net.minecraft.network.chat.Component.translatable("tfc.tooltip.time_delta_hours_minutes", wait / CalendarDate.HOUR, String.format(java.util.Locale.ROOT, "%02d", wait % CalendarDate.HOUR * 60 / CalendarDate.HOUR)))
                    : net.minecraft.network.chat.Component.translatable("tfc.tooltip.animal.cannot_pluck_old_or_sick"));
                return InteractionResult.FAIL;
            }
            var key = ResourceKey.create(Registries.DAMAGE_TYPE, LFC.id("pluck"));
            hurtServer(server, new DamageSource(server.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(key)), getMaxHealth() * .15f);
            player.getInventory().placeItemBackInInventory(new ItemStack(Items.FEATHER, 1 + random.nextInt(3)), net.minecraft.util.Prediction.SERVER_ONLY);
            plucked = now; return InteractionResult.SUCCESS;
        }
        return super.mobInteract(player, hand);
    }
    SoundEvent sound(String action) { return BuiltInRegistries.SOUND_EVENT.getValue(LFC.id("entity." + species() + "." + action)); }
    @Override protected SoundEvent getAmbientSound() { return sound("ambient"); }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return sound("hurt"); }
    @Override protected SoundEvent getDeathSound() { return sound("death"); }
    @Override protected void playStepSound(BlockPos pos, BlockState state) { playSound(sound("step"), .15f, 1f); }
}

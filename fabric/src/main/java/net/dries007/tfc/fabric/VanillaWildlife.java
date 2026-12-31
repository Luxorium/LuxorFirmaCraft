/* Adapted from TFC's TFCFox, TFCPanda, TFCOcelot, TFCFrog and TFCArmadillo, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.mojang.datafixers.util.Pair;
import net.dries007.tfc.fabric.mixin.FrogAiAccess;
import net.dries007.tfc.fabric.mixin.OcelotAccess;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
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
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.ai.ActivityData;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.*;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.sensing.SensorType;
import net.minecraft.world.entity.animal.armadillo.Armadillo;
import net.minecraft.world.entity.animal.armadillo.ArmadilloAi;
import net.minecraft.world.entity.animal.feline.Ocelot;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.frog.FrogVariants;
import net.minecraft.world.entity.animal.panda.Panda;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.gamerules.GameRules;

/** Vanilla animals carrying TFC's climate variants, diets, trust and breeding rules. */
final class VanillaWildlife
{
    static final Map<String, EntityType<? extends Animal>> TYPES = new LinkedHashMap<>();
    static final TagKey<EntityType<?>> LAND_PREDATORS = TagKey.create(Registries.ENTITY_TYPE, LFC.id("land_predators"));
    private static final TagKey<EntityType<?>> RAMMING = TagKey.create(Registries.ENTITY_TYPE, LFC.id("ramming_animals")), CAT_PREY = TagKey.create(Registries.ENTITY_TYPE, LFC.id("hunted_by_cats"));
    static EntityType<FoxAnimal> FOX;
    static EntityType<PandaAnimal> PANDA;
    static EntityType<OcelotAnimal> OCELOT;
    static EntityType<FrogAnimal> FROG;
    static EntityType<ArmadilloAnimal> ARMADILLO;

    static void register()
    {
        FOX = add("fox", EntityType.Builder.of(FoxAnimal::new, MobCategory.CREATURE).sized(.6f, .7f).eyeHeight(.4f).clientTrackingRange(8), Fox.createAttributes());
        PANDA = add("panda", EntityType.Builder.of(PandaAnimal::new, MobCategory.CREATURE).sized(1.3f, 1.25f).clientTrackingRange(10), Panda.createAttributes().add(Attributes.STEP_HEIGHT, 1));
        OCELOT = add("ocelot", EntityType.Builder.of(OcelotAnimal::new, MobCategory.CREATURE).sized(.6f, .7f).clientTrackingRange(10), Ocelot.createAttributes());
        FROG = add("frog", EntityType.Builder.of(FrogAnimal::new, MobCategory.CREATURE).sized(.5f, .5f).clientTrackingRange(10), Frog.createAttributes());
        ARMADILLO = add("armadillo", EntityType.Builder.of(ArmadilloAnimal::new, MobCategory.CREATURE).sized(.7f, .65f).eyeHeight(.26f).clientTrackingRange(10), Armadillo.createAttributes());
    }
    static <T extends Animal> EntityType<T> add(String name, EntityType.Builder<T> builder, AttributeSupplier.Builder attributes)
    {
        var key = ResourceKey.<EntityType<?>>create(Registries.ENTITY_TYPE, LFC.id(name));
        EntityType<T> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
        TYPES.put(name, type); FabricDefaultAttributeRegistry.register(type, attributes);
        LFC.item("spawn_egg/" + name, p -> new SpawnEggItem(p.spawns(type)));
        return type;
    }
    static TagKey<Item> item(String name) { return TagKey.create(Registries.ITEM, LFC.id(name)); }
    static TagKey<Block> block(String name) { return TagKey.create(Registries.BLOCK, LFC.id(name)); }
    static boolean fresh(Entity animal, ItemStack stack) { return !(animal.level() instanceof ServerLevel server) || !Survival.isRotten(server, stack); }
    /** Average sea level temperature, and rainfall, of the animal's surroundings. */
    static float[] climate(ServerLevelAccessor level, BlockPos pos)
    {
        final var fallback = Geology.region(level.getLevel()).environment(pos.getX(), pos.getZ());
        final var climate = GeneratedChunkData.loaded(level.getLevel(), pos.getX(), pos.getZ(), fallback).orElse(fallback);
        final float u = (pos.getX() & 15) / 16f, v = (pos.getZ() & 15) / 16f;
        return new float[]{climate.temperature().getValue(u, v), climate.rainfall().getValue(u, v)};
    }
    /** Animals ignore predators that are standing still or sneaking. */
    static AvoidEntityGoal<PathfinderMob> avoidPredators(PathfinderMob mob, double far, double near)
    {
        return new AvoidEntityGoal<>(mob, PathfinderMob.class, 8, far, near, e -> e.getType().builtInRegistryHolder().is(LAND_PREDATORS))
        {
            @Override public boolean canUse()
            {
                return super.canUse() && !((toAvoid.isSteppingCarefully() || toAvoid.getDeltaMovement().length() < .01) && !toAvoid.isInWater());
            }
        };
    }

    static final class FoxAnimal extends Fox
    {
        FoxAnimal(EntityType<? extends Fox> type, Level level) { super(type, level); }
        @Override protected void populateDefaultEquipmentSlots(RandomSource source, DifficultyInstance difficulty)
        {
            if (random.nextFloat() < .15f) BuiltInRegistries.ITEM.get(item("fox_spawns_with")).flatMap(set -> set.getRandomElement(random))
                .ifPresent(found -> setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(found.value())));
        }
        @Override protected void registerGoals()
        {
            super.registerGoals();
            goalSelector.removeAllGoals(goal -> goal instanceof BreedGoal || goal.getClass() == FoxEatBerriesGoal.class);
            goalSelector.addGoal(4, avoidPredators(this, 1.6, 1.4));
            goalSelector.addGoal(10, new RaidBushes());
        }
        void variant(Fox.Variant variant) { applyImplicitComponent(DataComponents.FOX_VARIANT, variant); }
        @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, SpawnGroupData group)
        {
            SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, group);
            variant(climate(level, blockPosition())[0] < 0 ? Fox.Variant.SNOW : Fox.Variant.RED); return result;
        }
        @Override public Fox getBreedOffspring(ServerLevel level, AgeableMob other)
        {
            FoxAnimal fox = FOX.create(level, EntitySpawnReason.BREEDING);
            if (fox != null && other instanceof FoxAnimal parent) fox.variant(random.nextBoolean() ? getVariant() : parent.getVariant());
            return fox;
        }
        @Override public boolean isFood(ItemStack stack) { return false; }
        boolean raid(ServerLevel level, BlockPos pos)
        {
            BlockState state = level.getBlockState(pos);
            if (!ripe(state) || !getMainHandItem().isEmpty()) return false;
            String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().replace("plant/", "").replace("_bush", "");
            playSound(SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, 1, 1);
            setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(LFC.item("food/" + name)));
            BerryPlants.picked(level, pos, state); return true;
        }
        static boolean ripe(BlockState state)
        {
            return state.is(block("fox_raidable")) && state.hasProperty(BerryPlants.LIFE) && state.getValue(BerryPlants.LIFE) == BerryPlants.Life.FRUITING;
        }
        final class RaidBushes extends FoxEatBerriesGoal
        {
            RaidBushes() { super(1.2, 12, 1); }
            @Override protected boolean isValidTarget(LevelReader level, BlockPos pos) { return ripe(level.getBlockState(pos)); }
            @Override protected void onReachedTarget()
            {
                if (level() instanceof ServerLevel server && server.getGameRules().get(GameRules.MOB_GRIEFING)) raid(server, blockPos);
            }
            @Override public boolean canUse() { return super.canUse() && getMainHandItem().isEmpty(); }
        }
    }

    static final class PandaAnimal extends Panda
    {
        PandaAnimal(EntityType<? extends Panda> type, Level level) { super(type, level); }
        @Override protected void registerGoals()
        {
            super.registerGoals(); goalSelector.removeAllGoals(goal -> goal instanceof BreedGoal);
            goalSelector.addGoal(6, new AvoidEntityGoal<>(this, PathfinderMob.class, 8, 2, 2, e -> isWorried() && canPerformAction() && e.getType().builtInRegistryHolder().is(LAND_PREDATORS)));
        }
        /** Breeding is disabled, but spawn eggs and other mods may still ask for a cub. */
        @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob parent)
        {
            Panda cub = PANDA.create(level, EntitySpawnReason.BREEDING);
            if (cub != null) { if (parent instanceof Panda other) cub.setGeneFromParents(this, other); cub.setAttributes(); }
            return cub;
        }
        @Override public InteractionResult mobInteract(Player player, InteractionHand hand)
        {
            return isBaby() && isFood(player.getItemInHand(hand)) ? InteractionResult.PASS : super.mobInteract(player, hand); // Feeding must not age cubs
        }
        @Override public boolean canFallInLove() { return false; }
    }

    static final class OcelotAnimal extends Ocelot
    {
        private static final EntityDataAccessor<Float> FAMILIARITY = SynchedEntityData.defineId(OcelotAnimal.class, EntityDataSerializers.FLOAT);
        private long nextFeed = Long.MIN_VALUE;
        OcelotAnimal(EntityType<? extends Ocelot> type, Level level) { super(type, level); }
        private OcelotAccess trust() { return (OcelotAccess) (Object) this; }
        boolean trusting() { return trust().tfc$isTrusting(); }
        float familiarity() { return entityData.get(FAMILIARITY); }
        void familiarity(float value) { entityData.set(FAMILIARITY, Math.clamp(value, 0f, 1f)); }
        @Override protected void registerGoals()
        {
            super.registerGoals();
            goalSelector.removeAllGoals(goal -> goal instanceof TemptGoal || goal instanceof BreedGoal); targetSelector.removeAllGoals(goal -> true);
            goalSelector.addGoal(3, new TemptGoal(this, .6, stack -> stack.is(item("cat_food")), true) { @Override protected boolean canScare() { return super.canScare() && !trusting(); } });
            targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false, (prey, level) -> !(prey instanceof Player) && prey.getType().builtInRegistryHolder().is(CAT_PREY)));
        }
        @Override public boolean removeWhenFarAway(double distance) { return false; }
        @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { super.defineSynchedData(builder); builder.define(FAMILIARITY, 0f); }
        @Override protected void addAdditionalSaveData(ValueOutput out) { super.addAdditionalSaveData(out); out.putFloat("familiarity", familiarity()); out.putLong("nextFeed", nextFeed); }
        @Override protected void readAdditionalSaveData(ValueInput in) { super.readAdditionalSaveData(in); familiarity(in.getFloatOr("familiarity", 0)); nextFeed = in.getLongOr("nextFeed", Long.MIN_VALUE); }
        @Override public boolean isFood(ItemStack stack) { return stack.is(item("ocelot_food")) && fresh(this, stack); }
        @Override public boolean checkSpawnObstruction(LevelReader level) { return level.isUnobstructed(this) && !level.containsAnyLiquid(getBoundingBox()); }
        @Override public void setInLove(Player player) {}
        @Override public InteractionResult mobInteract(Player player, InteractionHand hand)
        {
            ItemStack held = player.getItemInHand(hand);
            if (!isFood(held)) return super.mobInteract(player, hand);
            if (level() instanceof ServerLevel server)
            {
                long now = CalendarSystem.playerTicks(server);
                if (now > nextFeed)
                {
                    familiarity(familiarity() + .1f); trust().tfc$setTrusting(true); nextFeed = now + LivestockAnimal.DAY; held.consume(1, player);
                    playSound(SoundEvents.GENERIC_EAT.value(), getSoundVolume(), getVoicePitch());
                    if (familiarity() > .99f) befriend(server);
                }
            }
            return InteractionResult.SUCCESS;
        }
        private void befriend(ServerLevel server)
        {
            final boolean baby = isBaby();
            convertTo(PetAnimal.TYPES.get("cat"), ConversionParams.single(this, false, false), EntitySpawnReason.CONVERSION, cat -> {
                cat.finalizeSpawn(server, server.getCurrentDifficultyAt(blockPosition()), EntitySpawnReason.CONVERSION, null);
                if (!baby) { cat.setBirthTick(CalendarSystem.playerTicks(server) - (cat.adulthoodDays() + 1) * LivestockAnimal.DEFAULT_DAY); cat.setBaby(false); }
            });
        }
    }

    static final class FrogAnimal extends Frog
    {
        private static final EntityDataAccessor<Boolean> MALE = SynchedEntityData.defineId(FrogAnimal.class, EntityDataSerializers.BOOLEAN);
        private static final EntityDataAccessor<Float> FAMILIARITY = SynchedEntityData.defineId(FrogAnimal.class, EntityDataSerializers.FLOAT);
        private static final Brain.Provider<Frog> BRAIN = Brain.provider(List.of(SensorType.NEAREST_LIVING_ENTITIES, SensorType.HURT_BY, SensorType.FROG_ATTACKABLES, SensorType.FOOD_TEMPTATIONS, SensorType.IS_IN_WATER),
            frog -> FrogAiAccess.tfc$activities());
        long lastMated = Long.MIN_VALUE, nextFeed = Long.MIN_VALUE;
        private FrogAnimal mate;
        private int courting;
        FrogAnimal(EntityType<? extends Frog> type, Level level) { super(type, level); }
        boolean male() { return entityData.get(MALE); }
        void male(boolean male) { entityData.set(MALE, male); }
        float familiarity() { return entityData.get(FAMILIARITY); }
        void familiarity(float value) { entityData.set(FAMILIARITY, value); }
        @Override protected Brain<Frog> makeBrain(Brain.Packed packed) { return BRAIN.makeBrain(this, packed); }
        @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { super.defineSynchedData(builder); builder.define(MALE, true); builder.define(FAMILIARITY, 0f); }
        @Override protected void addAdditionalSaveData(ValueOutput out)
        {
            super.addAdditionalSaveData(out); out.putBoolean("male", male()); out.putFloat("familiarity", familiarity()); out.putLong("lastMated", lastMated); out.putLong("nextFeed", nextFeed);
        }
        @Override protected void readAdditionalSaveData(ValueInput in)
        {
            super.readAdditionalSaveData(in); male(in.getBooleanOr("male", false)); familiarity(in.getFloatOr("familiarity", 0)); lastMated = in.getLongOr("lastMated", 0); nextFeed = in.getLongOr("nextFeed", 0);
        }
        @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, SpawnGroupData group)
        {
            SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, group); float temperature = climate(level, blockPosition())[0];
            applyImplicitComponent(DataComponents.FROG_VARIANT, level.registryAccess().lookupOrThrow(Registries.FROG_VARIANT).getOrThrow(temperature < 0 ? FrogVariants.COLD : temperature > 18 ? FrogVariants.WARM : FrogVariants.TEMPERATE));
            male(random.nextBoolean()); return result;
        }
        @Override public boolean isFood(ItemStack stack) { return stack.is(item("frog_food")) && fresh(this, stack); }
        private boolean ready(long now) { return now > lastMated + 12 * LivestockAnimal.DAY && familiarity() > .3f && now < nextFeed; }
        @Override public boolean canMate(Animal animal)
        {
            return animal != this && animal instanceof FrogAnimal other && other.male() != male() && level() instanceof ServerLevel server
                && ready(CalendarSystem.playerTicks(server)) && other.ready(CalendarSystem.playerTicks(server));
        }
        @Override protected void customServerAiStep(ServerLevel level) { super.customServerAiStep(level); court(level); }
        /** The male walks to a willing female for three to five seconds, after which she carries spawn. */
        void court(ServerLevel level)
        {
            if (mate == null)
            {
                if (!male() || (tickCount + getId()) % 200 != 0) return;
                mate = level.getEntitiesOfClass(FrogAnimal.class, getBoundingBox().inflate(16), this::canMate).stream().filter(this::hasLineOfSight).min(java.util.Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
                courting = 60 + random.nextInt(50); return;
            }
            if (!mate.isAlive() || !canMate(mate) || courting < -1) { finishCourting(level); return; }
            BehaviorUtils.lockGazeAndWalkToEachOther(this, mate, 1, 2);
            if (--courting <= 0 && closerThan(mate, 3)) { mate.spawnChildFromBreeding(level, this); finishCourting(level); }
        }
        private void finishCourting(ServerLevel level) { lastMated = CalendarSystem.playerTicks(level); mate = null; }
        @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other)
        {
            if (other instanceof FrogAnimal frog && frog != this) { spawnChildFromBreeding(level, frog); return null; }
            FrogAnimal frog = FROG.create(level, EntitySpawnReason.BREEDING);
            if (frog != null) frog.getBrain().setMemory(MemoryModuleType.LONG_JUMP_COOLDOWN_TICKS, 100 + random.nextInt(41));
            return frog;
        }
        @Override public InteractionResult mobInteract(Player player, InteractionHand hand)
        {
            ItemStack held = player.getItemInHand(hand);
            if (!isFood(held)) return super.mobInteract(player, hand);
            if (level() instanceof ServerLevel server)
            {
                long now = CalendarSystem.playerTicks(server);
                if (now > nextFeed) { familiarity(familiarity() + .1f); nextFeed = now + LivestockAnimal.DAY; usePlayerItem(player, hand, held); playSound(SoundEvents.FROG_EAT); }
            }
            return InteractionResult.SUCCESS;
        }
    }

    static final class ArmadilloAnimal extends Armadillo
    {
        private static final EntityDataAccessor<Boolean> MALE = SynchedEntityData.defineId(ArmadilloAnimal.class, EntityDataSerializers.BOOLEAN);
        private static final long SCUTE_TICKS = 30 * 1200;
        private static final Brain.Provider<Armadillo> BRAIN = Brain.provider(List.of(SensorType.NEAREST_LIVING_ENTITIES, SensorType.HURT_BY, SensorType.FOOD_TEMPTATIONS, SensorType.NEAREST_ADULT, SensorType.ARMADILLO_SCARE_DETECTED), a -> activities());
        long produced;
        private int loseInterest;
        ArmadilloAnimal(EntityType<? extends Animal> type, Level level) { super(type, level); }
        boolean male() { return entityData.get(MALE); }
        void male(boolean male) { entityData.set(MALE, male); }
        private static RunOne<Armadillo> idle()
        {
            return new RunOne<>(ImmutableMap.of(MemoryModuleType.WALK_TARGET, MemoryStatus.VALUE_ABSENT), List.of(Pair.of(RandomStroll.stroll(1f), 1), Pair.of(SetWalkTargetFromLookTarget.create(1f, 3), 1), Pair.of(new DoNothing(30, 60), 1)));
        }
        private static List<ActivityData<Armadillo>> activities()
        {
            ImmutableList.Builder<Pair<Integer, ? extends BehaviorControl<? super Armadillo>>> core = ImmutableList.builder(), rest = ImmutableList.builder(), flee = ImmutableList.builder(), scared = ImmutableList.builder();
            core.add(Pair.of(0, new Swim<Armadillo>(.8f))); core.add(Pair.of(1, new ArmadilloAi.ArmadilloPanic(2))); core.add(Pair.of(2, new LookAtTargetSink(45, 90)));
            core.add(Pair.of(3, new MoveToTargetSink() { @Override protected boolean checkExtraStartConditions(ServerLevel level, Mob body) { return !(body instanceof Armadillo a && a.isScared()) && super.checkExtraStartConditions(level, body); } }));
            core.add(Pair.of(4, new CountDownCooldownTicks(MemoryModuleType.TEMPTATION_COOLDOWN_TICKS))); core.add(Pair.of(5, new CountDownCooldownTicks(MemoryModuleType.GAZE_COOLDOWN_TICKS)));
            rest.add(Pair.of(0, SetEntityLookTargetSometimes.create(EntityTypes.PLAYER, 6, UniformInt.of(30, 60)))); rest.add(Pair.of(1, new FollowTemptation(a -> a.isBaby() ? 1.5f : 1.25f)));
            rest.add(Pair.of(2, BabyFollowAdult.create(UniformInt.of(5, 16), 1.25f))); rest.add(Pair.of(3, new RandomLookAround(UniformInt.of(150, 250), 30, 0, 0))); rest.add(Pair.of(4, idle()));
            flee.add(Pair.of(10, SetWalkTargetAwayFrom.entity(MemoryModuleType.AVOID_TARGET, 2, 15, false))); flee.add(Pair.of(11, idle()));
            scared.add(Pair.of(0, new ArmadilloAi.ArmadilloBallUp()));
            return List.of(ActivityData.create(Activity.CORE, core.build()), ActivityData.create(Activity.IDLE, rest.build()),
                ActivityData.create(Activity.AVOID, flee.build(), Set.of(Pair.of(MemoryModuleType.AVOID_TARGET, MemoryStatus.VALUE_PRESENT))),
                ActivityData.create(Activity.PANIC, scared.build(), Set.of(Pair.of(MemoryModuleType.DANGER_DETECTED_RECENTLY, MemoryStatus.VALUE_PRESENT), Pair.of(MemoryModuleType.IS_PANICKING, MemoryStatus.VALUE_ABSENT))));
        }
        @Override protected Brain<Armadillo> makeBrain(Brain.Packed packed) { return BRAIN.makeBrain(this, packed); }
        @Override public boolean isScaredBy(LivingEntity entity) { return entity.getType().builtInRegistryHolder().is(LAND_PREDATORS) && !entity.isSleeping() || super.isScaredBy(entity); }
        /** Vanilla's own step would run its private brain activities and a separate scute timer, so this replaces it. */
        @Override protected void customServerAiStep(ServerLevel level)
        {
            Brain<Armadillo> brain = getBrain();
            if (tickCount % 10 == 0)
            {
                LivingEntity avoided = brain.getMemory(MemoryModuleType.AVOID_TARGET).orElse(null);
                if (avoided != null && (!avoided.isAlive() || avoided.distanceToSqr(this) > 400)) brain.eraseMemory(MemoryModuleType.AVOID_TARGET);
                else if (avoided == null) brain.getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES).flatMap(seen -> seen.findClosest(e -> !(e instanceof Player)
                    && (e.getType().builtInRegistryHolder().is(LAND_PREDATORS) && !e.isSleeping() || e.getType().builtInRegistryHolder().is(RAMMING)))).ifPresent(e -> brain.setMemory(MemoryModuleType.AVOID_TARGET, e));
            }
            if (isScared() && !brain.hasMemoryValue(MemoryModuleType.DANGER_DETECTED_RECENTLY)) rollOut();
            brain.tick(level, this);
            brain.setActiveActivityToFirstValid(List.of(Activity.PANIC, Activity.AVOID, Activity.IDLE));
            if (isScared() && loseInterest > 0) loseInterest -= random.nextInt(5);
            shed(level);
        }
        void shed(ServerLevel level)
        {
            long now = CalendarSystem.playerTicks(level);
            if (!isAlive() || isBaby() || now < produced + SCUTE_TICKS) return;
            playSound(SoundEvents.ARMADILLO_SCUTE_DROP, 1, (random.nextFloat() - random.nextFloat()) * .2f + 1);
            spawnAtLocation(level, new ItemStack(Items.ARMADILLO_SCUTE)); gameEvent(net.minecraft.world.level.gameevent.GameEvent.ENTITY_PLACE); produced = now;
        }
        @Override public void tick()
        {
            super.tick();
            if (level().isClientSide()) return;
            if (level().getGameTime() % 4000 == 0 && random.nextInt(2000) == 0) setBaby(false);
            if (!isScared() && loseInterest < 180) loseInterest = 180 + random.nextInt(181);
        }
        @Override public boolean canBeSeenAsEnemy() { return (level().isClientSide() || loseInterest > 0) && super.canBeSeenAsEnemy(); }
        @Override public boolean canAgeUp() { return false; }
        @Override public InteractionResult mobInteract(Player player, InteractionHand hand) { return InteractionResult.PASS; }
        @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) { return super.hurtServer(level, source, isScared() ? amount - 1 : amount); }
        @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) { return ARMADILLO.create(level, EntitySpawnReason.BREEDING); }
        @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, SpawnGroupData group)
        {
            SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, group);
            male(random.nextBoolean()); setBaby(random.nextFloat() < .1f); produced = CalendarSystem.playerTicks(level.getLevel()) - random.nextInt(20_000); return result;
        }
        @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { super.defineSynchedData(builder); builder.define(MALE, true); }
        @Override protected void addAdditionalSaveData(ValueOutput out)
        {
            super.addAdditionalSaveData(out); out.putBoolean("male", male()); out.putBoolean("baby", isBaby()); out.putLong("produced", produced); out.putInt("PredatorLoseInterestTime", loseInterest);
        }
        @Override protected void readAdditionalSaveData(ValueInput in)
        {
            super.readAdditionalSaveData(in); male(in.getBooleanOr("male", false)); setBaby(in.getBooleanOr("baby", isBaby())); produced = in.getLongOr("produced", 0); loseInterest = in.getIntOr("PredatorLoseInterestTime", 0);
        }
        @Override public float getWalkTargetValue(BlockPos pos, LevelReader level) { return level.getBlockState(pos.below()).is(block("bush_plantable_on")) ? 10 : level.getPathfindingCostFromLightLevels(pos) - .5f; }
    }
}

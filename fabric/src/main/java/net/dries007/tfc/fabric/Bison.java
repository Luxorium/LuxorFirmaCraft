/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.Comparator;
import java.util.EnumSet;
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
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

final class Bison extends AgeableMob
{
    private static final EntityDataAccessor<Boolean> MALE = SynchedEntityData.defineId(Bison.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> TELEGRAPH = SynchedEntityData.defineId(Bison.class, EntityDataSerializers.INT);
    private static final TagKey<EntityType<?>> PREDATORS = TagKey.create(Registries.ENTITY_TYPE, LFC.id("land_predators"));
    private static final TagKey<EntityType<?>> NOT_RAMMED = TagKey.create(Registries.ENTITY_TYPE, LFC.id("not_rammed_by_rammers"));
    private static final TargetingConditions RAM_TARGET = TargetingConditions.forCombat().range(9);
    static EntityType<Bison> TYPE;
    private static SoundEvent ambient, death, hurt, step, attack, impact;
    private int cooldown, lastHurtTimestamp;
    private String spawnType;

    static void register()
    {
        final ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LFC.id("bison"));
        TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
            EntityType.Builder.of(Bison::new, MobCategory.CREATURE).sized(1.5f, 2f).clientTrackingRange(10).build(key));
        FabricDefaultAttributeRegistry.register(TYPE, Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 40)
            .add(Attributes.MOVEMENT_SPEED, 0.12).add(Attributes.ATTACK_DAMAGE, 6)
            .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.STEP_HEIGHT, 1));
        SpawnPlacements.register(TYPE, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Bison::canSpawn);
        LFC.item("spawn_egg/bison", props -> new SpawnEggItem(props.spawns(TYPE)));
        LFC.item("large_raw_hide", net.minecraft.world.item.Item::new);
        ambient = sound("entity.bison.ambient");
        death = sound("entity.bison.death");
        hurt = sound("entity.bison.hurt");
        step = sound("entity.bison.step");
        attack = sound("entity.bison.attack");
        impact = sound("entity.ramming.impact");
    }

    private static SoundEvent sound(String name)
    {
        final var id = LFC.id(name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    private static boolean canSpawn(EntityType<Bison> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random)
    {
        if (reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.CHUNK_GENERATION) return true;
        final WorldGenLevel world = level instanceof WorldGenLevel generation ? generation : level.getLevel();
        final var fauna = net.dries007.tfc.fabric.common.entities.Fauna.MANAGER.get(LFC.id("bison"));
        if (fauna == null) return false;
        if (random.nextInt(Math.max(1, fauna.chance())) != 0) return false;
        if (fauna.solidGround() && !level.getBlockState(pos.below()).is(BlockTags.VALID_SPAWN)) return false;
        if (fauna.maxBrightness() >= 0 && level.getRawBrightness(pos, 0) > fauna.maxBrightness()) return false;
        if (fauna.distanceBelowSeaLevel() >= 0 && pos.getY() > level.getLevel().getSeaLevel() - fauna.distanceBelowSeaLevel()) return false;
        if (!fauna.months().isEmpty())
        {
            final int month = CalendarSystem.now(level.getLevel()).localMonth(pos.getZ()).getValue() - 1;
            if (fauna.months().stream().noneMatch(value -> value.ordinal() == month)) return false;
        }
        final var climate = Geology.climateAt(world, pos.getX(), pos.getZ());
        final var rules = fauna.climate();
        final float groundwater = rules.ignoresRivers() ? climate.rainfall() : Geology.averageGroundwater(world, pos.getX(), pos.getZ());
        final float temperature = climate.temperature() - Math.clamp((pos.getY() - 63) * 0.16225f, 0f, 17.822f);
        final var forest = Geology.region(world).environment(pos.getX(), pos.getZ()).forestType();
        final int density = forest.getDensity();
        float rainVariance = climate.rainfallVariance();
        if (rules.isRainVarianceAbsolute()) rainVariance = Math.abs(rainVariance);
        else if (!CalendarSystem.now(level.getLevel()).localMonth(pos.getZ()).equals(CalendarSystem.now(level.getLevel()).month())) rainVariance = -rainVariance;
        return temperature >= rules.getMinTemp() && temperature <= rules.getMaxTemp()
            && groundwater >= rules.getMinGroundwater() && groundwater <= rules.getMaxGroundwater()
            && rainVariance >= rules.getMinRainVariance() && rainVariance <= rules.getMaxRainVariance()
            && density >= rules.getMinForest() && density <= rules.getMaxForest()
            && (rules.getTypes().isEmpty() || rules.getTypes().contains(forest))
            && pos.getY() >= rules.getMinElevation() && pos.getY() <= rules.getMaxElevation();
    }

    Bison(EntityType<? extends Bison> type, Level level)
    {
        super(type, level);
        getNavigation().setCanFloat(true);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder)
    {
        super.defineSynchedData(builder);
        builder.define(MALE, true);
        builder.define(TELEGRAPH, 0);
    }

    boolean male() { return entityData.get(MALE); }
    int telegraph() { return entityData.get(TELEGRAPH); }
    @Override public boolean canAgeUp() { return false; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public boolean canBeLeashed() { return false; }

    @Override public float getAgeScale() { return isBaby() ? 0.7f : 1f; }

    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, SpawnGroupData data)
    {
        final SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, data);
        entityData.set(MALE, random.nextBoolean());
        setBaby(random.nextFloat() < 0.1f);
        cooldown = male() ? 600 + random.nextInt(401) : 1000 + random.nextInt(601);
        return result;
    }

    @Override protected void addAdditionalSaveData(ValueOutput output)
    {
        super.addAdditionalSaveData(output);
        output.putBoolean("male", male());
        output.putBoolean("baby", isBaby());
        output.putInt("tfc:ram_cooldown", cooldown);
        if (spawnType != null) output.putString("neoforge:spawn_type", spawnType);
    }

    @Override protected void readAdditionalSaveData(ValueInput input)
    {
        super.readAdditionalSaveData(input);
        entityData.set(MALE, input.getBooleanOr("male", true));
        if (!input.getInt("Age").isPresent()) setBaby(input.getBooleanOr("baby", isBaby()));
        spawnType = input.getString("neoforge:spawn_type").orElse(null);
        final var memories = input.childOrEmpty("Brain").childOrEmpty("memories");
        cooldown = input.getIntOr("tfc:ram_cooldown", memories.childOrEmpty("minecraft:ram_cooldown_ticks").getIntOr("value", 0));
    }

    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob mate)
    {
        return TYPE.create(level, EntitySpawnReason.BREEDING);
    }

    @Override public void tick()
    {
        super.tick();
        if (!level().isClientSide())
        {
            if (cooldown > 0) cooldown--;
            if (isBaby() && level().getGameTime() % 4000 == 0 && random.nextInt(2000) == 0) setBaby(false);
        }
    }

    @Override protected void registerGoals()
    {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new AvoidEntityGoal<>(this, LivingEntity.class, 15, 1.1, 1.1,
            entity -> !(entity instanceof Player) && entity.getType().builtInRegistryHolder().is(PREDATORS)));
        goalSelector.addGoal(2, new RamGoal());
        goalSelector.addGoal(3, new FollowAdultGoal());
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 1));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 6));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    @Override protected SoundEvent getAmbientSound() { return ambient; }
    @Override protected SoundEvent getHurtSound(DamageSource damage) { return hurt; }
    @Override protected SoundEvent getDeathSound() { return death; }
    @Override protected void playStepSound(BlockPos pos, BlockState state) { playSound(step, 0.15f, 1f); }

    private final class FollowAdultGoal extends Goal
    {
        private Bison adult;
        private int nextPath;

        FollowAdultGoal() { setFlags(EnumSet.of(Flag.MOVE)); }

        @Override public boolean canUse()
        {
            if (!isBaby()) return false;
            adult = level().getEntitiesOfClass(Bison.class, getBoundingBox().inflate(16), other -> !other.isBaby())
                .stream().min(Comparator.comparingDouble(Bison.this::distanceToSqr)).orElse(null);
            return adult != null && distanceToSqr(adult) > 25;
        }

        @Override public boolean canContinueToUse()
        {
            return isBaby() && adult != null && adult.isAlive() && distanceToSqr(adult) > 9 && distanceToSqr(adult) < 256;
        }

        @Override public void tick()
        {
            if (--nextPath <= 0)
            {
                nextPath = 10;
                getNavigation().moveTo(adult, 1.25);
            }
        }

        @Override public void stop() { adult = null; }
    }

    private final class RamGoal extends Goal
    {
        private LivingEntity target;
        private Vec3 destination;
        private float damageMultiplier;
        private int phase, ticks;

        RamGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean canUse()
        {
            if (!(level() instanceof ServerLevel server)) return false;
            final LivingEntity attacker = getLastHurtByMob();
            if (getLastHurtByMobTimestamp() != lastHurtTimestamp)
            {
                lastHurtTimestamp = getLastHurtByMobTimestamp();
                if (attacker != null && attacker.isAlive() && distanceToSqr(attacker) < 400) cooldown = 0;
            }
            if (cooldown > 0) return false;
            target = server.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(9), entity -> validTarget(server, entity))
                .stream().min(Comparator.comparingDouble(Bison.this::distanceToSqr)).orElse(null);
            return target != null;
        }

        private boolean validTarget(ServerLevel server, LivingEntity entity)
        {
            if (entity == Bison.this || entity.getType().builtInRegistryHolder().is(NOT_RAMMED) || !RAM_TARGET.test(server, Bison.this, entity)) return false;
            return !(entity instanceof Bison other) || male() && !isBaby() && other.male() && !other.isBaby()
                && other.getHealth() / other.getMaxHealth() >= 0.7f;
        }

        @Override public boolean canContinueToUse() { return target != null && target.isAlive() && ticks < 80; }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start()
        {
            phase = 0;
            ticks = 0;
            getNavigation().stop();
            damageMultiplier = Math.clamp((float) (1.2 * distanceToSqr(target) / 9), 0.25f, 2f);
        }
        @Override public void tick()
        {
            ticks++;
            getLookControl().setLookAt(target, 30, 30);
            if (phase == 0)
            {
                entityData.set(TELEGRAPH, Math.min(20, ticks));
                if (ticks >= 20)
                {
                    destination = target.position();
                    phase = 1;
                    ticks = 0;
                    playSound(attack, 1, getVoicePitch());
                    getNavigation().moveTo(destination.x, destination.y, destination.z, 3.0);
                }
            }
            else
            {
                if (level() instanceof ServerLevel server && getBoundingBox().inflate(0.75).intersects(target.getBoundingBox()))
                {
                    final DamageSource source = damageSources().noAggroMobAttack(Bison.this);
                    target.hurtServer(server, source, (float) getAttributeValue(Attributes.ATTACK_DAMAGE) * damageMultiplier);
                    final Vec3 direction = destination.subtract(position()).normalize();
                    target.knockback((isBaby() ? 1.0 : 2.5) * damageMultiplier * 0.6, -direction.x, -direction.z, source, 1f);
                    playSound(impact, 1, 1);
                    target = null;
                }
                else if (getNavigation().isDone() || ticks > 60) target = null;
            }
        }
        @Override public void stop()
        {
            entityData.set(TELEGRAPH, 0);
            getNavigation().stop();
            cooldown = male() ? 600 + random.nextInt(401) : 1000 + random.nextInt(601);
            target = null;
        }
    }
}

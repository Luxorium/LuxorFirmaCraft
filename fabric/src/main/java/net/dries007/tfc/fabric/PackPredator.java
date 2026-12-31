/* Adapted from TFC PackPredator, PackPredatorAi and PackLeaderSensor, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.ConversionParams;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Nocturnal pack hunters led by their most respected adult. Wolves can be befriended into dogs. */
final class PackPredator extends WildPredators
{
    static final String[] NAMES = {"wolf", "hyena", "direwolf"};
    static final Map<String, EntityType<PackPredator>> TYPES = new LinkedHashMap<>();
    private static final EntityDataAccessor<Integer> RESPECT = SynchedEntityData.defineId(PackPredator.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> FAMILIARITY = SynchedEntityData.defineId(PackPredator.class, EntityDataSerializers.FLOAT);
    private boolean howled;
    private long nextFeed = Long.MIN_VALUE;
    private PackPredator alpha;

    static void register()
    {
        for (String name : NAMES)
        {
            var key = ResourceKey.<EntityType<?>>create(Registries.ENTITY_TYPE, LFC.id(name));
            var builder = EntityType.Builder.of(PackPredator::new, MobCategory.CREATURE).clientTrackingRange(10);
            if (name.equals("direwolf")) builder.sized(1f, 1.2f); else builder.sized(.65f, .9f);
            if (name.equals("wolf")) builder.eyeHeight(.68f);
            var type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
            TYPES.put(name, type);
            FabricDefaultAttributeRegistry.register(type, Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 40).add(Attributes.MOVEMENT_SPEED, .3f)
                .add(Attributes.ATTACK_KNOCKBACK, 1).add(Attributes.ATTACK_DAMAGE, 6).add(Attributes.TEMPT_RANGE, 10).add(Attributes.STEP_HEIGHT, 1));
            LFC.item("spawn_egg/" + name, p -> new SpawnEggItem(p.spawns(type)));
        }
    }

    PackPredator(EntityType<? extends PackPredator> type, Level level) { super(type, level); }

    boolean tamable() { return species().equals("wolf"); }
    private boolean howls() { return !species().equals("hyena"); }
    int respect() { return entityData.get(RESPECT); }
    void respect(int value) { entityData.set(RESPECT, value); }
    float familiarity() { return entityData.get(FAMILIARITY); }
    void familiarity(float value) { entityData.set(FAMILIARITY, Math.clamp(value, 0f, 1f)); }
    PackPredator alpha() { return alpha == null || !alpha.isAlive() || alpha.level() != level() ? this : alpha; }
    boolean isFood(ItemStack stack)
    {
        return tamable() && stack.is(TagKey.create(Registries.ITEM, LFC.id("dog_food"))) && (!(level() instanceof ServerLevel server) || !Survival.isRotten(server, stack));
    }

    @Override String soundName() { return switch (species()) { case "wolf" -> "tfc_wolf"; case "hyena" -> "hyena"; default -> "dog"; }; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder)
    {
        super.defineSynchedData(builder); builder.define(RESPECT, 0); builder.define(FAMILIARITY, 0f);
    }
    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, SpawnGroupData data)
    {
        SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, data); respect(random.nextInt(10)); return result;
    }
    @Override protected void addAdditionalSaveData(ValueOutput out)
    {
        super.addAdditionalSaveData(out); out.putInt("respect", respect()); out.putFloat("familiarity", familiarity()); out.putLong("nextFeed", nextFeed);
    }
    @Override protected void readAdditionalSaveData(ValueInput in)
    {
        super.readAdditionalSaveData(in); respect(in.getIntOr("respect", 0)); familiarity(in.getFloatOr("familiarity", 0)); nextFeed = in.getLongOr("nextFeed", Long.MIN_VALUE);
    }

    /** Only the alpha picks a quarry. The others join it. */
    @Override boolean canHunt() { return alpha() == this && super.canHunt(); }
    @Override protected void registerGoals()
    {
        super.registerGoals();
        goalSelector.addGoal(4, new TemptGoal(this, 1.2, this::isFood, false)
        {
            @Override public boolean canUse() { return tamable() && !isSleeping() && super.canUse(); }
            @Override public void start() { super.start(); passiveTicks = Math.max(passiveTicks, 400); setTarget(null); }
        });
        goalSelector.addGoal(5, new FollowAlpha());
    }
    @Override public void tick()
    {
        super.tick();
        if (!(level() instanceof ServerLevel server)) return;
        if (tickCount % 120 == 1) findAlpha();
        final PackPredator leader = alpha();
        if (leader != this)
        {
            home = leader.home();
            if (leader.passiveTicks > 0 && getTarget() != null) { setTarget(null); passiveTicks = Math.max(passiveTicks, 200); }
            else if (getTarget() == null && leader.getTarget() != null && leader.getTarget().isAlive() && super.canHunt()) setTarget(leader.getTarget());
        }
        else if (tickCount % 20 == 0 && (blockPosition().distSqr(home()) > 10000 || isInWater() && blockPosition().distSqr(home()) < 9))
        {
            var found = net.minecraft.world.entity.ai.util.LandRandomPos.getPos(this, 10, 5);
            if (found != null) { home = net.minecraft.core.BlockPos.containing(found); getNavigation().moveTo(found.x, found.y, found.z, 1); }
        }
        final long time = Math.floorMod(server.getOverworldClockTime(), 24000);
        if (!howled && howls() && time > 18000 && time < 19000 && random.nextInt(10) == 0)
        {
            playSound(howl(), getSoundVolume() * 1.2f, getVoicePitch()); howled = true;
        }
        if (time > 19000) howled = false;
    }
    /** The vanilla howl this used was replaced by per-variant wolf ambience, so the pack uses TFC's own wolf call. */
    private net.minecraft.sounds.SoundEvent howl() { return BuiltInRegistries.SOUND_EVENT.getValue(LFC.id("entity.tfc_wolf.ambient")); }
    void findAlpha()
    {
        int highest = respect(); PackPredator leader = this;
        for (PackPredator other : level().getEntitiesOfClass(PackPredator.class, getBoundingBox().inflate(32), e -> e != this && e.isAlive() && e.getType() == getType() && !e.isBaby()))
        {
            final int rank = other.respect();
            if (rank == highest) other.respect(rank + (rank > 0 ? -1 : 1)); // Equal ranks would leave two alphas
            if (rank > highest) { highest = rank; leader = other; }
        }
        alpha = leader;
    }
    @Override public boolean doHurtTarget(ServerLevel server, Entity target)
    {
        final boolean hit = super.doHurtTarget(server, target);
        if (hit && !target.isAlive()) respect(respect() + random.nextInt(3));
        return hit;
    }
    @Override public boolean hurtServer(ServerLevel server, DamageSource source, float amount)
    {
        if (source.getEntity() instanceof LivingEntity attacker && !(attacker instanceof Player p && (p.isCreative() || p.isSpectator()))) alert(attacker);
        else if (isSleeping()) alert(null);
        return super.hurtServer(server, source, amount);
    }
    private void alert(LivingEntity attacker)
    {
        for (PackPredator other : level().getEntitiesOfClass(PackPredator.class, getBoundingBox().inflate(16), e -> e.isAlive() && e.getType() == getType()))
        {
            other.huntedTicks = other.passiveTicks = 0; other.sleeping(false);
            if (attacker != null && other != attacker) other.setTarget(attacker);
        }
    }
    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand)
    {
        final ItemStack held = player.getItemInHand(hand);
        if (!isFood(held)) return super.mobInteract(player, hand);
        if (level() instanceof ServerLevel server)
        {
            final long now = CalendarSystem.playerTicks(server);
            if (now > nextFeed)
            {
                familiarity(familiarity() + .1f); nextFeed = now + LivestockAnimal.DAY; held.consume(1, player);
                playSound(SoundEvents.GENERIC_EAT.value(), getSoundVolume(), getVoicePitch());
                if (familiarity() > .99f) befriend(server);
            }
        }
        return InteractionResult.SUCCESS;
    }
    PetAnimal befriend(ServerLevel server)
    {
        final boolean baby = isBaby(), male = male();
        return convertTo(PetAnimal.TYPES.get("dog"), ConversionParams.single(this, false, false), EntitySpawnReason.CONVERSION, dog -> {
            dog.finalizeSpawn(server, server.getCurrentDifficultyAt(blockPosition()), EntitySpawnReason.CONVERSION, null);
            dog.setMale(male);
            final long now = CalendarSystem.playerTicks(server);
            dog.setBirthTick(baby ? now : now - (dog.adulthoodDays() + 1) * LivestockAnimal.DEFAULT_DAY);
            dog.setBaby(baby);
        });
    }
    private final class FollowAlpha extends Goal
    {
        private int delay;
        FollowAlpha() { setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse() { return !isSleeping() && getTarget() == null && alpha() != PackPredator.this && distanceToSqr(alpha()) > 36; }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public void start() { delay = 0; }
        @Override public void tick() { if (--delay <= 0) { delay = 10; getNavigation().moveTo(alpha(), 1.1); } }
        @Override public void stop() { getNavigation().stop(); }
    }
}

/* Adapted from TFCRabbit and TFC's mammal properties, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Comparator;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.level.gamerules.GameRules;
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

/** A garden-raiding rabbit with TFC's calendar age, familiarity, pregnancy and inherited colours. */
final class RabbitAnimal extends Rabbit
{
    static EntityType<RabbitAnimal> TYPE;
    private static final int ADULT_DAYS = 30, USES = 40, GESTATION = 19, CHILDREN = 6;
    private static final EntityDataAccessor<Boolean> MALE = SynchedEntityData.defineId(RabbitAnimal.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> OLD = SynchedEntityData.defineId(RabbitAnimal.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> FAMILIARITY = SynchedEntityData.defineId(RabbitAnimal.class, EntityDataSerializers.FLOAT);
    int geneticSize = 16, uses, moreCarrots;
    boolean fertilized;
    long birth, oldTick = -1, fed = Long.MIN_VALUE, mated = Long.MIN_VALUE, familiarityTick = Long.MIN_VALUE, pregnant = -1;
    CompoundTag genes;
    private String spawnType;

    static void register()
    {
        TYPE = VanillaWildlife.add("rabbit", EntityType.Builder.of(RabbitAnimal::new, MobCategory.CREATURE).sized(.4f, .5f).clientTrackingRange(8),
            Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH, 12).add(Attributes.MOVEMENT_SPEED, .3f).add(Attributes.ATTACK_DAMAGE, 3));
    }
    RabbitAnimal(EntityType<? extends Rabbit> type, Level level) { super(type, level); }
    boolean male() { return entityData.get(MALE); }
    void male(boolean male) { entityData.set(MALE, male); }
    boolean old() { return entityData.get(OLD); }
    float familiarity() { return entityData.get(FAMILIARITY); }
    void familiarity(float value) { entityData.set(FAMILIARITY, Math.clamp(value, 0f, 1f)); }
    void variant(Variant variant) { applyImplicitComponent(DataComponents.RABBIT_VARIANT, variant); }
    void size(int size)
    {
        geneticSize = Math.clamp(size, 1, 32); var scale = getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(.8 + (geneticSize - 1) * .4 / 31);
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { super.defineSynchedData(builder); builder.define(MALE, true); builder.define(OLD, false); builder.define(FAMILIARITY, 0f); }
    @Override protected void registerGoals()
    {
        super.registerGoals();
        goalSelector.removeAllGoals(goal -> goal instanceof BreedGoal || goal instanceof TemptGoal || goal instanceof AvoidEntityGoal<?> || goal instanceof MoveToBlockGoal);
        goalSelector.addGoal(2, new Mate());
        goalSelector.addGoal(3, new TemptGoal(this, 1.25, this::isFood, false));
        goalSelector.addGoal(4, VanillaWildlife.avoidPredators(this, 2.2, 2.2));
        goalSelector.addGoal(5, new RaidGarden());
    }
    @Override protected float getJumpPower() { return .42f * getBlockJumpFactor() + getJumpBoostPower(); }
    @Override public void jumpFromGround()
    {
        super.jumpFromGround();
        if (getDeltaMovement().x == 0 || getDeltaMovement().z == 0)
            setDeltaMovement(getDeltaMovement().add(new Vec3(moveControl.getWantedX(), moveControl.getWantedY(), moveControl.getWantedZ()).subtract(position()).normalize().scale(.1)));
    }
    @Override public boolean isFood(ItemStack stack) { return stack.is(VanillaWildlife.item("rabbit_food")); }
    @Override public boolean canAgeUp() { return false; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public net.minecraft.network.chat.Component getTypeName()
    { return net.minecraft.network.chat.Component.translatable(getType().getDescriptionId() + (male() ? ".male" : ".female")); }
    @Override public float getWalkTargetValue(BlockPos pos, LevelReader level) { return level.getBlockState(pos.below()).is(VanillaWildlife.block("bush_plantable_on")) ? 10 : level.getPathfindingCostFromLightLevels(pos); }
    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, SpawnGroupData group)
    {
        SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, group);
        if (reason != EntitySpawnReason.BREEDING)
        {
            long now = CalendarSystem.playerTicks(level.getLevel());
            male(random.nextBoolean()); birth = now - (long) (random.nextFloat() * ADULT_DAYS * LivestockAnimal.DEFAULT_DAY * 1.4f);
            size(4 + random.nextInt(15)); oldTick = -1; familiarity(0); fertilized = false; variant(localVariant(level)); updateAge(now);
        }
        pregnant = -1; return result;
    }
    private Variant localVariant(ServerLevelAccessor level)
    {
        float[] climate = VanillaWildlife.climate(level, blockPosition()); return variant(climate[0], climate[1], random.nextInt(100));
    }
    static Variant variant(float temperature, float rainfall, int roll)
    {
        if (temperature < 0) return roll < 80 ? Variant.WHITE : Variant.WHITE_SPLOTCHED;
        if (rainfall < 125) return Variant.GOLD;
        return roll < 50 ? Variant.BROWN : roll < 90 ? Variant.SALT : Variant.BLACK;
    }
    void updateAge(long now)
    {
        boolean child = now <= birth + ADULT_DAYS * LivestockAnimal.DEFAULT_DAY; if (isBaby() != child) setBaby(child);
        entityData.set(OLD, oldTick != -1 && now > oldTick);
    }
    boolean hungry(long now) { return fed == Long.MIN_VALUE || now > fed + LivestockAnimal.DAY; }
    boolean ready(long now) { return !isBaby() && !old() && familiarity() >= .3f && !fertilized && !hungry(now) && (mated == Long.MIN_VALUE || now >= mated + LivestockAnimal.DAY); }
    @Override public boolean canMate(Animal animal)
    {
        if (!(animal instanceof RabbitAnimal other) || other == this || other.male() == male() || !(level() instanceof ServerLevel server)) return false;
        long now = CalendarSystem.playerTicks(server); return ready(now) && other.ready(now);
    }
    @Override public void customServerAiStep(ServerLevel level)
    {
        super.customServerAiStep(level); if (moreCarrots > 0) moreCarrots = Math.max(0, moreCarrots - random.nextInt(3));
    }
    @Override public void tick()
    {
        super.tick();
        if (!(level() instanceof ServerLevel server) || tickCount % 20 != 0) return;
        long now = CalendarSystem.playerTicks(server); updateAge(now);
        if (familiarity() > 0 && familiarity() < .3f && familiarityTick != Long.MIN_VALUE && familiarityTick != -1 && now > familiarityTick + 2 * LivestockAnimal.DAY)
        {
            long days = (now - familiarityTick - LivestockAnimal.DAY) / LivestockAnimal.DAY; familiarity(familiarity() - .02f * days); familiarityTick += days * LivestockAnimal.DAY;
        }
        if (!isBaby() && oldTick == -1 && uses > USES) oldTick = now + (1L + random.nextInt(5)) * LivestockAnimal.DAY;
        birthIfDue(server, CalendarSystem.now(server).totalDays());
    }
    boolean birthIfDue(ServerLevel server, long today)
    {
        if (!fertilized || pregnant <= 0 || today < pregnant + GESTATION) return false;
        for (int i = 1 + random.nextInt(CHILDREN); i > 0; i--) { RabbitAnimal baby = createBaby(server); if (baby != null) { baby.setPos(position()); server.addFreshEntity(baby); } }
        fertilized = false; pregnant = -1; genes = null; uses += 10; return true;
    }
    @Override public Rabbit getBreedOffspring(ServerLevel server, AgeableMob other)
    {
        if (other == this) return male() ? null : createBaby(server);
        if (other instanceof RabbitAnimal father && !male() && father.male() && !fertilized)
        {
            fertilized = true; pregnant = CalendarSystem.now(server).totalDays(); genes = new CompoundTag();
            genes.putInt("size", geneticSize + father.geneticSize); genes.putBoolean("runt", random.nextInt(20) == 0);
            genes.putInt("variant1", getVariant().id()); genes.putInt("variant2", father.getVariant().id());
            fed = father.fed = CalendarSystem.playerTicks(server) - LivestockAnimal.DAY; father.uses += 5;
        }
        return null;
    }
    private RabbitAnimal createBaby(ServerLevel server)
    {
        RabbitAnimal child = TYPE.create(server, EntitySpawnReason.BREEDING); if (child == null) return null;
        child.male(random.nextBoolean()); child.birth = CalendarSystem.playerTicks(server); child.setBaby(true);
        child.familiarity(familiarity() < .9f ? familiarity() / 2 : familiarity() * .9f);
        if (genes != null) child.size(genes.getBooleanOr("runt", false) ? 1 : (int) Math.floor(genes.getIntOr("size", 16) / 2.0 + random.nextInt(7) - 3));
        if (genes != null && genes.contains("variant2") && random.nextInt(10) != 0) child.variant(Variant.byId(genes.getIntOr(random.nextBoolean() ? "variant1" : "variant2", 0)));
        else child.variant(localVariant(server));
        return child;
    }
    @Override public InteractionResult mobInteract(Player player, InteractionHand hand)
    {
        ItemStack stack = player.getItemInHand(hand); if (!isFood(stack)) return super.mobInteract(player, hand);
        if (!(level() instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        long now = CalendarSystem.playerTicks(server); if (!hungry(now)) return InteractionResult.FAIL;
        heal(1); fed = familiarityTick = now;
        if (isBaby() || familiarity() < .35f)
        {
            familiarity(isBaby() ? familiarity() + .06f : Math.min(.35f, familiarity() + .06f));
            FishingAdvancements.fed(player, this);
        }
        stack.consume(1, player); playSound(SoundEvents.PLAYER_BURP, 1, 1); return InteractionResult.SUCCESS;
    }
    @Override protected void addAdditionalSaveData(ValueOutput out)
    {
        super.addAdditionalSaveData(out); out.putBoolean("gender", male()); out.putByte("lastAge", (byte) (isBaby() ? 0 : old() ? 2 : 1)); out.putInt("geneticSize", geneticSize); out.putInt("uses", uses);
        out.putBoolean("fertilized", fertilized); out.putFloat("familiarity", familiarity()); out.putLong("lastFamiliarityTick", familiarityTick); out.putLong("birthTick", birth); out.putLong("oldTick", oldTick);
        out.putLong("lastFedTick", fed); out.putLong("lastMateTick", mated); out.putLong("pregnant", pregnant); out.putInt("TFCMoreCarrotTicks", moreCarrots);
        if (genes != null) out.store("genes", CompoundTag.CODEC, genes); if (spawnType != null) out.putString("neoforge:spawn_type", spawnType);
    }
    @Override protected void readAdditionalSaveData(ValueInput in)
    {
        super.readAdditionalSaveData(in); male(in.getBooleanOr("gender", true)); size(in.getIntOr("geneticSize", 16)); uses = in.getIntOr("uses", 0); fertilized = in.getBooleanOr("fertilized", false);
        familiarity(in.getFloatOr("familiarity", 0)); familiarityTick = in.getLongOr("lastFamiliarityTick", Long.MIN_VALUE); birth = in.getLongOr("birthTick", 0); oldTick = in.getLongOr("oldTick", -1);
        fed = in.getLongOr("lastFedTick", Long.MIN_VALUE); mated = in.getLongOr("lastMateTick", Long.MIN_VALUE); pregnant = in.getLongOr("pregnant", -1); moreCarrots = in.getIntOr("TFCMoreCarrotTicks", 0);
        genes = in.read("genes", CompoundTag.CODEC).orElse(null); spawnType = in.getString("neoforge:spawn_type").orElse(null);
        if (level() instanceof ServerLevel server) updateAge(CalendarSystem.playerTicks(server));
    }
    private final class Mate extends Goal
    {
        private RabbitAnimal mate; private int time;
        Mate() { setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse()
        {
            if (!male() || tickCount % 20 != 0 || !(level() instanceof ServerLevel server) || !ready(CalendarSystem.playerTicks(server))) return false;
            mate = level().getEntitiesOfClass(RabbitAnimal.class, getBoundingBox().inflate(8), RabbitAnimal.this::canMate).stream().min(Comparator.comparingDouble(RabbitAnimal.this::distanceToSqr)).orElse(null);
            return mate != null;
        }
        @Override public boolean canContinueToUse() { return mate != null && mate.isAlive() && !mate.fertilized && time < 110; }
        @Override public void start() { time = 0; }
        @Override public void tick()
        {
            time++; getLookControl().setLookAt(mate); getNavigation().moveTo(mate, .8);
            if (time >= 60 && distanceToSqr(mate) < 9 && level() instanceof ServerLevel server) { mate.getBreedOffspring(server, RabbitAnimal.this); mate.mated = mated = CalendarSystem.playerTicks(server); mate = null; }
        }
        @Override public void stop() { mate = null; getNavigation().stop(); }
    }
    final class RaidGarden extends MoveToBlockGoal
    {
        private boolean wants, can;
        RaidGarden() { super(RabbitAnimal.this, .7f, 16); }
        @Override public boolean canUse()
        {
            if (nextStartTick <= 0)
            {
                if (!(level() instanceof ServerLevel server) || !server.getGameRules().get(GameRules.MOB_GRIEFING)) return false;
                can = false; wants = moreCarrots == 0;
            }
            return super.canUse();
        }
        @Override public boolean canContinueToUse() { return can && super.canContinueToUse(); }
        @Override public void tick()
        {
            super.tick(); getLookControl().setLookAt(blockPos.getX() + .5, blockPos.getY() + 1, blockPos.getZ() + .5, 10, getMaxHeadXRot());
            if (!isReachedTarget()) return;
            if (can) eat(blockPos.above()); can = false; nextStartTick = 10;
        }
        @Override protected boolean isValidTarget(LevelReader level, BlockPos pos)
        {
            if (!wants || can || !level.getBlockState(pos).is(VanillaWildlife.block("farmlands")) || !level.getBlockState(pos.above()).is(VanillaWildlife.block("rabbit_raidable"))) return false;
            return can = true;
        }
    }
    void eat(BlockPos crop) { if (level().getBlockState(crop).is(VanillaWildlife.block("rabbit_raidable"))) { level().destroyBlock(crop, false, this); moreCarrots = 40; } }
}

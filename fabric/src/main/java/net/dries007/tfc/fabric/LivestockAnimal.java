/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.animals.AnimalConfig;
import net.dries007.tfc.fabric.config.TFCConfig;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Calendar-based livestock traits and the original TFC saved field names. */
abstract class LivestockAnimal extends Animal
{
    static final long DAY = 24_000, DEFAULT_DAY = 28_800;
    private static final EntityDataAccessor<Boolean> MALE = SynchedEntityData.defineId(LivestockAnimal.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> FAMILIARITY = SynchedEntityData.defineId(LivestockAnimal.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Long> BIRTH = SynchedEntityData.defineId(LivestockAnimal.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> OLD = SynchedEntityData.defineId(LivestockAnimal.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> LIFE = SynchedEntityData.defineId(LivestockAnimal.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SIZE = SynchedEntityData.defineId(LivestockAnimal.class, EntityDataSerializers.INT);
    protected boolean fertilized;
    protected int uses, geneticSize = 16;
    protected long fed = Long.MIN_VALUE, mated = Long.MIN_VALUE, familiarityTick = Long.MIN_VALUE;
    protected String spawnType;

    LivestockAnimal(EntityType<? extends Animal> type, Level level) { super(type, level); }
    abstract String species();
    abstract AnimalConfig animalConfig();
    int adulthoodDays() { return animalConfig().adulthoodDays().get(); }
    int elderlyUses() { return animalConfig().uses().get(); }
    boolean eatsRotten() { return animalConfig().eatsRottenFood().get(); }
    boolean male() { return entityData.get(MALE); }
    float familiarity() { return entityData.get(FAMILIARITY); }
    long birthTick() { return entityData.get(BIRTH); }
    long oldTick() { return entityData.get(OLD); }
    boolean old() { return entityData.get(LIFE) == 2; }
    int geneticSize() { return entityData.get(SIZE); }
    void setGeneticSize(int value)
    {
        geneticSize = Math.clamp(value, 1, 32); entityData.set(SIZE, geneticSize);
        var scale = getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
        if (scale != null) scale.setBaseValue(.8f + (geneticSize - 1) * (.4f / 31f));
    }
    void setMale(boolean value) { entityData.set(MALE, value); }
    void setFamiliarity(float value) { entityData.set(FAMILIARITY, Math.clamp(value, 0f, 1f)); }
    void setBirthTick(long value) { entityData.set(BIRTH, value); }
    void setOldTick(long value) { entityData.set(OLD, value); }
    boolean readyToMate(long now) { return !isBaby() && !old() && familiarity() >= .3f && !fertilized && !hungry(now) && (mated == Long.MIN_VALUE || now >= mated + DAY); }
    @Override public boolean canMate(Animal other)
    {
        if (!(other instanceof LivestockAnimal mate) || other == this || other.getType() != getType() || mate.male() == male() || !(level() instanceof ServerLevel server)) return false;
        final long now = CalendarSystem.playerTicks(server); return readyToMate(now) && mate.readyToMate(now);
    }
    /** One wild animal in twenty is a recent baby, the others have been adults for up to one more childhood. */
    static long randomBirth(long now, int adulthoodDays, net.minecraft.util.RandomSource random)
    {
        if (random.nextFloat() < .05f) return now - random.nextInt((int) (Math.clamp(adulthoodDays, 1, 10) * DEFAULT_DAY));
        return now - ((long) adulthoodDays + random.nextInt(Math.max(1, adulthoodDays))) * DEFAULT_DAY;
    }
    /** What every newborn gets from its mother. */
    void bornTo(LivestockAnimal mother, long now)
    {
        setMale(mother.random.nextBoolean()); setBirthTick(now); setBaby(true); familiarityTick = now;
        setFamiliarity(mother.familiarity() < .9f ? mother.familiarity() / 2f : mother.familiarity() * .9f);
    }
    @Override protected void registerGoals() {} // The brain owns movement.
    @Override protected net.minecraft.world.entity.ai.Brain<?> makeBrain(net.minecraft.world.entity.ai.Brain.Packed packed) { return LivestockBrain.make(this, packed); }
    @SuppressWarnings("unchecked") @Override public net.minecraft.world.entity.ai.Brain<? extends LivestockAnimal> getBrain() { return (net.minecraft.world.entity.ai.Brain<? extends LivestockAnimal>) super.getBrain(); }
    @Override protected void customServerAiStep(ServerLevel server) { super.customServerAiStep(server); tickBrain(server); }
    @SuppressWarnings("unchecked") void tickBrain(ServerLevel server)
    {
        ((net.minecraft.world.entity.ai.Brain<LivestockAnimal>) getBrain()).tick(server, this); LivestockBrain.update(this);
    }
    @Override public boolean hurtServer(ServerLevel server, net.minecraft.world.damagesource.DamageSource source, float amount)
    {
        final boolean hurt = super.hurtServer(server, source, amount);
        if (hurt && source.getEntity() instanceof net.minecraft.world.entity.LivingEntity attacker) LivestockBrain.hurtBy(this, attacker);
        return hurt;
    }
    @Override public float getWalkTargetValue(net.minecraft.core.BlockPos pos, net.minecraft.world.level.LevelReader level)
    { return level.getBlockState(pos.below()).is(VanillaWildlife.block("bush_plantable_on")) ? 10 : level.getPathfindingCostFromLightLevels(pos); }
    @Override public net.minecraft.network.chat.Component getTypeName()
    { return net.minecraft.network.chat.Component.translatable(getType().getDescriptionId() + (male() ? ".male" : ".female")); }
    @Override public boolean isInWall() { return !level().isClientSide() && super.isInWall(); }
    @Override protected void pushEntities() { if (!level().isClientSide()) super.pushEntities(); }
    @Override public boolean isFood(ItemStack stack)
    { return stack.is(VanillaWildlife.item(species() + "_food")) && (eatsRotten() || !(level() instanceof ServerLevel server) || !Survival.isRotten(server, stack)); }
    boolean isPregnantForDisplay() { return false; }
    /** Shown when a fed animal is offered more food. */
    void describe(Player player) {}
    // The calendar controls adulthood. Vanilla otherwise counts down even while time is paused.
    @Override public int getAge()
    {
        final int age = super.getAge();
        return !level().isClientSide() && age < 0 ? BABY_START_AGE : age;
    }
    @Override public boolean canAgeUp() { return false; }
    @Override public float getAgeScale() { return isBaby() ? .5f : 1f; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder)
    {
        super.defineSynchedData(builder); builder.define(MALE, true); builder.define(FAMILIARITY, 0f); builder.define(BIRTH, 0L); builder.define(OLD, -1L); builder.define(LIFE, 1); builder.define(SIZE, 16);
    }
    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor world, DifficultyInstance difficulty, EntitySpawnReason reason, SpawnGroupData group)
    {
        SpawnGroupData result = super.finalizeSpawn(world, difficulty, reason, group);
        if (reason != EntitySpawnReason.BREEDING)
        {
            long now = CalendarSystem.playerTicks(world.getLevel());
            setMale(random.nextBoolean()); setBirthTick(randomBirth(now, adulthoodDays(), random)); familiarityTick = now; uses = 0;
            setGeneticSize(4 + random.nextInt(15)); setOldTick(-1); setFamiliarity(0); fertilized = false;
            updateAge(now);
        }
        return result;
    }
    private void updateAge(long now)
    {
        int age = oldTick() != -1 && now > oldTick() ? 2 : now > birthTick() + adulthoodDays() * DEFAULT_DAY ? 1 : 0;
        entityData.set(LIFE, age); boolean child = age == 0; if (isBaby() != child) setBaby(child);
    }
    @Override public void tick()
    {
        super.tick();
        if (level() instanceof ServerLevel server && server.getGameTime() % 20 == 0)
        {
            FamiliarityView.update(this, isPregnantForDisplay());
            long now = CalendarSystem.playerTicks(server); updateAge(now);
            if (familiarity() > 0 && familiarity() < TFCConfig.SERVER.familiarityDecayLimit.get().floatValue() && familiarityTick != Long.MIN_VALUE && familiarityTick != -1 && now > familiarityTick + 2 * DAY)
            {
                long days = (now - familiarityTick - DAY) / DAY;
                setFamiliarity(familiarity() - .02f * days); familiarityTick += days * DAY;
            }
            if (!isBaby() && oldTick() == -1 && uses > elderlyUses()) setOldTick(now + (1L + random.nextInt(5)) * DAY);
        }
    }
    boolean hungry(long now) { return fed == Long.MIN_VALUE || now > fed + DAY; }
    @Override public InteractionResult mobInteract(Player player, InteractionHand hand)
    {
        ItemStack stack = player.getItemInHand(hand);
        if (!isFood(stack)) return super.mobInteract(player, hand);
        if (!(level() instanceof ServerLevel server)) return InteractionResult.CONSUME;
        long now = CalendarSystem.playerTicks(server);
        if (!hungry(now)) { describe(player); return InteractionResult.FAIL; }
        final var crumbs = new net.minecraft.core.particles.ItemParticleOption(net.minecraft.core.particles.ParticleTypes.ITEM, net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(stack));
        server.sendParticles(crumbs, getX() + .5, getEyeY(), getZ(), 5, 0, 0, 0, .05);
        heal(1); fed = familiarityTick = now;
        final float cap = animalConfig().familiarityCap().get().floatValue();
        if (isBaby() || familiarity() < cap)
        {
            setFamiliarity(isBaby() ? familiarity() + .06f : Math.min(cap, familiarity() + .06f));
            FishingAdvancements.fed(player, this);
        }
        if (!player.getAbilities().instabuild)
        {
            RecipeBowl bowl = stack.get(RecipeBowl.TYPE);
            var remainder = stack.getItem().getCraftingRemainder();
            if (bowl != null) player.getInventory().placeItemBackInInventory(bowl.stack().copy(), net.minecraft.util.Prediction.SERVER_ONLY);
            if (remainder != null) player.getInventory().placeItemBackInInventory(remainder.create(), net.minecraft.util.Prediction.SERVER_ONLY);
            stack.shrink(1);
        }
        playSound(net.minecraft.sounds.SoundEvents.PLAYER_BURP, 1f, 1f);
        return InteractionResult.SUCCESS_SERVER;
    }
    @Override protected void addAdditionalSaveData(ValueOutput out)
    {
        super.addAdditionalSaveData(out);
        out.putBoolean("gender", male()); out.putByte("lastAge", (byte)(isBaby() ? 0 : old() ? 2 : 1));
        out.putInt("geneticSize", geneticSize); out.putInt("uses", uses); out.putBoolean("fertilized", fertilized);
        out.putFloat("familiarity", familiarity()); out.putLong("lastFamiliarityTick", familiarityTick);
        out.putLong("birthTick", birthTick()); out.putLong("oldTick", oldTick()); out.putLong("lastFedTick", fed); out.putLong("lastMateTick", mated);
        if (spawnType != null) out.putString("neoforge:spawn_type", spawnType);
    }
    @Override protected void readAdditionalSaveData(ValueInput in)
    {
        super.readAdditionalSaveData(in);
        setMale(in.getBooleanOr("gender", true)); setGeneticSize(in.getIntOr("geneticSize", 16)); uses = in.getIntOr("uses", 0);
        fertilized = in.getBooleanOr("fertilized", false); setFamiliarity(in.getFloatOr("familiarity", 0));
        familiarityTick = in.getLongOr("lastFamiliarityTick", Long.MIN_VALUE); setBirthTick(in.getLongOr("birthTick", 0));
        setOldTick(in.getLongOr("oldTick", -1)); fed = in.getLongOr("lastFedTick", Long.MIN_VALUE); mated = in.getLongOr("lastMateTick", Long.MIN_VALUE);
        spawnType = in.getString("neoforge:spawn_type").orElse(null);
        if (level() instanceof ServerLevel server) updateAge(CalendarSystem.playerTicks(server));
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

final class Poultry extends LivestockAnimal
{
    static final Map<String, EntityType<Poultry>> TYPES = new LinkedHashMap<>();
    static final String[] NAMES = {"chicken", "duck", "quail"};
    private long produced, plucked = Long.MIN_VALUE;
    private boolean crowed;
    float flap, oldFlap, flapSpeed, oldFlapSpeed, flapping = 1;

    static void register()
    {
        AnimalYield.register();
        for (String name : NAMES)
        {
            var key = ResourceKey.<EntityType<?>>create(Registries.ENTITY_TYPE, LFC.id(name));
            EntityType<Poultry> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
                EntityType.Builder.of(Poultry::new, MobCategory.CREATURE).sized(.4f, .7f).eyeHeight(.644f).clientTrackingRange(10).build(key));
            TYPES.put(name, type);
            FabricDefaultAttributeRegistry.register(type, Chicken.createAttributes().add(Attributes.STEP_HEIGHT, 1.5));
            LFC.item("spawn_egg/" + name, properties -> new SpawnEggItem(properties.spawns(type)));
        }
    }
    Poultry(EntityType<? extends Poultry> type, Level level) { super(type, level); getNavigation().setCanFloat(true); }
    String species() { return BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath(); }
    @Override int adulthoodDays() { return switch (species()) { case "duck" -> 32; case "quail" -> 22; default -> 24; }; }
    @Override int elderlyUses() { return switch (species()) { case "duck" -> 72; case "quail" -> 48; default -> 100; }; }
    @Override boolean eatsRotten() { return !species().equals("duck"); }
    int productTicks() { return switch (species()) { case "duck" -> 32 * 1200; case "quail" -> 28 * 1200; default -> 30 * 1200; }; }
    @Override public boolean isFood(ItemStack stack)
    {
        TagKey<Item> tag = TagKey.create(Registries.ITEM, LFC.id(species() + "_food"));
        return stack.is(tag);
    }
    @Override protected void registerGoals()
    {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 2));
        TagKey<EntityType<?>> predators = TagKey.create(Registries.ENTITY_TYPE, LFC.id("land_predators"));
        TagKey<EntityType<?>> rammers = TagKey.create(Registries.ENTITY_TYPE, LFC.id("ramming_animals"));
        goalSelector.addGoal(1, new AvoidEntityGoal<>(this, LivingEntity.class, 15, 1.3, 1.3,
            other -> !(other instanceof Player) && (other.getType().builtInRegistryHolder().is(predators) || other.getType().builtInRegistryHolder().is(rammers))));
        goalSelector.addGoal(2, new NestGoal());
        goalSelector.addGoal(3, new TemptGoal(this, 1, this::isFood, false));
        goalSelector.addGoal(4, new MateGoal());
        goalSelector.addGoal(5, new FollowAdultGoal());
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 1));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 6));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }
    @Override public AgeableMob getBreedOffspring(ServerLevel server, AgeableMob other)
    {
        if (other instanceof Poultry mate && mate != this && mate.getType() == getType() && !male() && mate.male() && !fertilized)
        {
            fertilized = true; fed = mate.fed = CalendarSystem.playerTicks(server) - DAY; mate.uses += 5;
        }
        return null;
    }
    boolean readyForEgg(ServerLevel level)
    {
        return !male() && !isBaby() && !old() && familiarity() > .15f && (produced <= 0 || CalendarSystem.playerTicks(level) - produced >= productTicks());
    }
    /** Called by the nest box while this bird sits on it. */
    void nesting(ServerLevel level, BlockPos pos, NestBox.Data nest)
    {
        if (!readyForEgg(level)) { stopRiding(); return; }
        if (random.nextInt(7) != 0) return;
        if (nest.hasRoom())
        {
            ItemStack egg = makeEgg(level); level.playSound(null, pos, SoundEvents.CHICKEN_EGG, net.minecraft.sounds.SoundSource.BLOCKS, 1, 1);
            if (!nest.layEgg(egg)) net.minecraft.world.level.block.Block.popResource(level, pos, egg);
            fertilized = false; produced = CalendarSystem.playerTicks(level); uses++;
        }
        stopRiding();
    }
    private ItemStack makeEgg(ServerLevel level)
    {
        ItemStack egg = new ItemStack(Items.EGG);
        if (fertilized)
        {
            Poultry baby = TYPES.get(species()).create(level, EntitySpawnReason.BREEDING);
            if (baby != null)
            {
                baby.setMale(random.nextBoolean()); baby.setBirthTick(CalendarSystem.playerTicks(level)); baby.setBaby(true);
                baby.setFamiliarity(familiarity() < .9f ? familiarity() / 2f : familiarity() * .9f);
                TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
                if (baby.save(output))
                {
                    egg.set(NestEgg.TYPE, new NestEgg(true, CalendarSystem.now(level).totalDays() + 8, Optional.of(output.buildResult())));
                    if (egg.has(SurvivalFood.TYPE)) egg.set(SurvivalFood.TYPE, new SurvivalFood(-3));
                }
            }
        }
        return egg;
    }
    @Override public InteractionResult mobInteract(Player player, InteractionHand hand)
    {
        if (hand == InteractionHand.MAIN_HAND && player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty() && level() instanceof ServerLevel server)
        {
            long now = CalendarSystem.playerTicks(server);
            if (isBaby() || old() || uses >= elderlyUses() || getHealth() / getMaxHealth() <= .15001f || (plucked > 0 && now < plucked + 1000))
            {
                final long wait = plucked + 1000 - now;
                player.sendOverlayMessage(plucked > 0 && wait > 0 ? net.minecraft.network.chat.Component.translatable("tfc.tooltip.animal.cannot_pluck",
                    net.minecraft.network.chat.Component.translatable("tfc.tooltip.time_delta_hours_minutes", wait / CalendarDate.HOUR, String.format(java.util.Locale.ROOT, "%02d", wait % CalendarDate.HOUR * 60 / CalendarDate.HOUR)))
                    : net.minecraft.network.chat.Component.translatable("tfc.tooltip.animal.cannot_pluck_old_or_sick"));
                return InteractionResult.FAIL;
            }
            var key = ResourceKey.create(Registries.DAMAGE_TYPE, LFC.id("pluck"));
            var damage = server.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(key);
            hurtServer(server, new DamageSource(damage), getMaxHealth() * .15f);
            ItemStack feathers = new ItemStack(Items.FEATHER, 1 + random.nextInt(3));
            player.getInventory().placeItemBackInInventory(feathers, net.minecraft.util.Prediction.SERVER_ONLY);
            uses++; plucked = now;
            return InteractionResult.SUCCESS;
        }
        return super.mobInteract(player, hand);
    }
    @Override protected void addAdditionalSaveData(ValueOutput output) { super.addAdditionalSaveData(output); output.putLong("produced", produced); output.putLong("plucked", plucked); }
    @Override protected void readAdditionalSaveData(ValueInput input) { super.readAdditionalSaveData(input); produced = input.getLongOr("produced", 0); plucked = input.getLongOr("plucked", Long.MIN_VALUE); }
    @Override public boolean causeFallDamage(double distance, float multiplier, DamageSource source) { return false; }
    @Override public void aiStep()
    {
        super.aiStep(); oldFlap = flap; oldFlapSpeed = flapSpeed;
        flapSpeed = Math.clamp(flapSpeed + (onGround() ? -1f : 4f) * .3f, 0f, 1f);
        if (isPassenger()) flapSpeed = 0;
        if (!onGround() && flapping < 1f) flapping = 1f;
        flapping *= .9f; Vec3 motion = getDeltaMovement();
        if (!onGround() && motion.y < 0) setDeltaMovement(motion.multiply(1, .6, 1));
        flap += flapping * 2;
    }
    @Override public void tick()
    {
        super.tick();
        if (level() instanceof ServerLevel server && species().equals("chicken"))
        {
            long time = Math.floorMod(CalendarSystem.now(server).ticks(), 24000);
            if (!crowed && time > 0 && time < 1000 && random.nextInt(10) == 0)
            {
                if (male()) playSound(sound("entity.rooster.cry"), 1.2f, getVoicePitch());
                else playSound(getAmbientSound(), .5f, getVoicePitch());
                crowed = true;
            }
            if (time > 1000) crowed = false;
        }
    }
    private SoundEvent sound(String id) { return BuiltInRegistries.SOUND_EVENT.getValue(LFC.id(id)); }
    private SoundEvent chickenSound(String action)
    {
        var variant = SoundEvents.CHICKEN_SOUNDS.get(net.minecraft.world.entity.animal.chicken.ChickenSoundVariants.SoundSet.CLASSIC);
        var sounds = isBaby() ? variant.babySounds() : variant.adultSounds();
        return switch (action) {
            case "ambient" -> sounds.ambientSound().orElseThrow().value();
            case "hurt" -> sounds.hurtSound().orElseThrow().value();
            case "death" -> sounds.deathSound().orElseThrow().value();
            default -> sounds.stepSound().orElseThrow().value();
        };
    }
    @Override protected SoundEvent getAmbientSound() { return species().equals("chicken") ? chickenSound("ambient") : sound("entity." + species() + ".ambient"); }
    @Override protected SoundEvent getDeathSound() { return species().equals("chicken") ? chickenSound("death") : sound("entity." + species() + ".death"); }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return species().equals("chicken") ? chickenSound("hurt") : sound("entity." + species() + ".hurt"); }
    @Override protected void playStepSound(BlockPos pos, net.minecraft.world.level.block.state.BlockState state)
    { playSound(species().equals("chicken") ? chickenSound("step") : sound("entity." + species() + ".step"), .15f, 1f); }

    private final class NestGoal extends Goal
    {
        private BlockPos target; private int walking;
        NestGoal() { setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse()
        {
            if (!(level() instanceof ServerLevel server) || isPassenger() || !readyForEgg(server) || tickCount % 100 != 0) return false;
            target = null; double best = Double.MAX_VALUE;
            for (BlockPos pos : BlockPos.betweenClosed(blockPosition().offset(-8, -3, -8), blockPosition().offset(8, 3, 8)))
                if (server.isLoaded(pos) && server.getBlockEntity(pos) instanceof NestBox.Data nest && nest.hasRoom())
                {
                    double distance = pos.distToCenterSqr(position());
                    if (distance < best) { best = distance; target = pos.immutable(); }
                }
            walking = 100; return target != null;
        }
        @Override public boolean canContinueToUse()
        { return target != null && walking > 0 && !isPassenger() && level() instanceof ServerLevel server && readyForEgg(server) && server.getBlockEntity(target) instanceof NestBox.Data nest && nest.hasRoom(); }
        @Override public void tick()
        {
            if (!(level() instanceof ServerLevel server) || target == null) return;
            // Climb onto the nest and settle; the nest box itself collects the egg from whoever sits on it.
            if (blockPosition().equals(target)) { Seat.sit(server, target, Poultry.this); target = null; return; }
            walking--;
            if (target.distToCenterSqr(position()) < 2.25) getMoveControl().setWantedPosition(target.getX()+.5, target.getY()+.4, target.getZ()+.5, 1);
            else if (walking % 20 == 0 || getNavigation().isDone()) getNavigation().moveTo(getNavigation().createPath(target, 0), 1);
        }
        @Override public void stop() { target = null; getNavigation().stop(); }
    }
    private final class FollowAdultGoal extends Goal
    {
        private Poultry adult;
        private int nextPath;
        FollowAdultGoal() { setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse()
        {
            if (!isBaby()) return false;
            adult = level().getEntitiesOfClass(Poultry.class, getBoundingBox().inflate(16), other -> other.getType() == getType() && !other.isBaby())
                .stream().min(Comparator.comparingDouble(Poultry.this::distanceToSqr)).orElse(null);
            return adult != null && distanceToSqr(adult) > 25;
        }
        @Override public boolean canContinueToUse()
        { return isBaby() && adult != null && adult.isAlive() && distanceToSqr(adult) > 9 && distanceToSqr(adult) < 256; }
        @Override public void tick() { if (--nextPath <= 0) { nextPath = 10; getNavigation().moveTo(adult, 1.25); } }
        @Override public void stop() { adult = null; getNavigation().stop(); }
    }
    private final class MateGoal extends Goal
    {
        private Poultry mate; private int time;
        MateGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse()
        {
            if (!(level() instanceof ServerLevel server) || !male() || tickCount % 200 != 0 || !readyToMate(CalendarSystem.playerTicks(server))) return false;
            long now = CalendarSystem.playerTicks(server);
            mate = level().getEntitiesOfClass(Poultry.class, getBoundingBox().inflate(8), other -> other.getType() == getType() && !other.male() && other.readyToMate(now))
                .stream().min(Comparator.comparingDouble(Poultry.this::distanceToSqr)).orElse(null);
            return mate != null;
        }
        @Override public boolean canContinueToUse() { return mate != null && mate.isAlive() && !mate.fertilized && time < 110; }
        @Override public void start() { time = 0; }
        @Override public void tick()
        {
            time++; getLookControl().setLookAt(mate); getNavigation().moveTo(mate, 1);
            if (time >= 60 && distanceToSqr(mate) < 9 && level() instanceof ServerLevel server)
            {
                mate.getBreedOffspring(server, Poultry.this); long now = CalendarSystem.playerTicks(server); mate.mated = now; mated = now; mate = null;
            }
        }
        @Override public void stop() { mate = null; getNavigation().stop(); }
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.animals.AnimalConfig;
import net.dries007.tfc.fabric.config.animals.OviparousAnimalConfig;
import net.dries007.tfc.fabric.config.TFCConfig;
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
    @Override String species() { return BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath(); }
    private OviparousAnimalConfig poultry()
    {
        final var config = TFCConfig.server(level());
        return switch (species())
        {
            case "duck" -> config.duckConfig;
            case "quail" -> config.quailConfig;
            default -> config.chickenConfig;
        };
    }
    @Override AnimalConfig animalConfig() { return poultry().inner().inner(); }
    int productTicks() { return poultry().inner().produceTicks().get(); }
    @Override protected net.minecraft.world.entity.EntityDimensions getDefaultDimensions(net.minecraft.world.entity.Pose pose)
    { return isBaby() ? getType().getDimensions().scale(.5f).withEyeHeight(.2975f) : super.getDefaultDimensions(pose); }
    /** Frightened birds jump higher. */
    @Override protected float getJumpPower()
    {
        final boolean high = !getMoveControl().hasWanted() || getMoveControl().getWantedY() <= getY() + .5 && getMoveControl().getSpeedModifier() > 1.1f;
        return high ? super.getJumpPower() * 1.2f : super.getJumpPower();
    }
    @Override protected void customServerAiStep(ServerLevel server)
    {
        super.customServerAiStep(server);
        if (server.getGameTime() % 20 == 0 && random.nextInt(3) == 0 && getBrain().isActive(net.minecraft.world.entity.schedule.Activity.AVOID)) getJumpControl().jump();
    }

    @Override public AgeableMob getBreedOffspring(ServerLevel server, AgeableMob other)
    {
        if (other == this && !male())
        {
            final Poultry child = TYPES.get(species()).create(server, EntitySpawnReason.BREEDING);
            if (child != null) child.bornTo(this, CalendarSystem.playerTicks(server));
            return child;
        }
        if (other instanceof Poultry mate && mate != this && mate.getType() == getType() && !male() && mate.male() && !fertilized)
        {
            fertilized = true; fed = mate.fed = CalendarSystem.playerTicks(server) - DAY; mate.uses += 5;
        }
        return null;
    }
    boolean readyForEgg(ServerLevel level)
    {
        return !male() && !isBaby() && !old() && familiarity() > poultry().inner().produceFamiliarity().get().floatValue() && (produced <= 0 || CalendarSystem.playerTicks(level) - produced >= productTicks());
    }
    /** Called by the nest box while this bird sits on it. */
    void nesting(ServerLevel level, BlockPos pos, NestBox.Data nest)
    {
        if (!readyForEgg(level)) { stopRiding(); return; }
        if (random.nextInt(7) != 0) return;
        if (nest.hasRoom())
        {
            final var product = new AnimalProduct(AnimalProduct.Kind.EGG, level, this, null, ItemStack.EMPTY, makeEgg(level));
            if (product.accepted()) uses = product.applyUses(uses);
            final ItemStack egg = product.item();
            level.playSound(null, pos, SoundEvents.CHICKEN_EGG, net.minecraft.sounds.SoundSource.BLOCKS, 1, 1);
            if (!egg.isEmpty() && nest.layEgg(egg)) egg.shrink(1);
            if (!egg.isEmpty()) net.minecraft.world.level.block.Block.popResource(level, pos, egg);
            fertilized = false;
            produced = CalendarSystem.playerTicks(level);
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
                baby.bornTo(this, CalendarSystem.playerTicks(level));
                TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
                if (baby.save(output))
                {
                    egg.set(NestEgg.TYPE, new NestEgg(true, CalendarSystem.now(level).totalDays() + poultry().hatchDays().get(), Optional.of(output.buildResult())));
                    if (egg.has(SurvivalFood.TYPE)) egg.set(SurvivalFood.TYPE, new SurvivalFood(-3));
                }
            }
        }
        return egg;
    }
    @Override public InteractionResult mobInteract(Player player, InteractionHand hand)
    {
        if (hand == InteractionHand.MAIN_HAND && player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty() && getHealth() / getMaxHealth() > .15001f && level() instanceof ServerLevel server)
        {
            long now = CalendarSystem.playerTicks(server);
            if (isBaby() || old() || uses >= elderlyUses() || (plucked > 0 && now < plucked + 1000))
            {
                final long wait = plucked + 1000 - now;
                player.sendOverlayMessage(plucked > 0 && wait > 0 ? net.minecraft.network.chat.Component.translatable("tfc.tooltip.animal.cannot_pluck",
                    net.minecraft.network.chat.Component.translatable("tfc.tooltip.time_delta_hours_minutes", wait / CalendarDate.HOUR, String.format(java.util.Locale.ROOT, "%02d", wait % CalendarDate.HOUR * 60 / CalendarDate.HOUR)))
                    : net.minecraft.network.chat.Component.translatable("tfc.tooltip.animal.cannot_pluck_old_or_sick"));
                return InteractionResult.FAIL;
            }
            final var product = new AnimalProduct(AnimalProduct.Kind.FEATHERS, server, this, player, ItemStack.EMPTY,
                new ItemStack(Items.FEATHER, 1 + random.nextInt(3)));
            if (product.accepted())
            {
                final var key = ResourceKey.create(Registries.DAMAGE_TYPE, LFC.id("pluck"));
                final var damage = server.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(key);
                hurtServer(server, new DamageSource(damage), getMaxHealth() * .15f);
                player.getInventory().placeItemBackInInventory(product.item(), net.minecraft.util.Prediction.SERVER_ONLY);
                uses = product.applyUses(uses);
            }
            plucked = now;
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
}

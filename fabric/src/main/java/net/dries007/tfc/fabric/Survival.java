/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import net.dries007.tfc.fabric.common.effect.ThirstEffect;
import net.dries007.tfc.fabric.util.data.Drinkable;

public final class Survival
{
    private static final float PASSIVE_EXHAUSTION = 20 * 4f / (2.5f * CalendarDate.DAY);
    private static final AttachmentType<Float> THIRST = AttachmentRegistry.create(LFC.id("thirst"),
        builder -> builder.persistent(Codec.floatRange(0, 100)).syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.targetOnly()));
    private static final AttachmentType<Long> LAST_DRINK = AttachmentRegistry.createPersistent(LFC.id("last_drink"), Codec.LONG);
    private static final AttachmentType<Float> LAST_FOOD = AttachmentRegistry.create(LFC.id("last_food"));
    private static final AttachmentType<Float> OVERHEAT = AttachmentRegistry.create(LFC.id("overheat"),
        builder -> builder.syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.targetOnly()));
    static final AttachmentType<Long> FOOD_CLOCK = AttachmentRegistry.create(LFC.id("food_clock"),
        builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));

    public static void register()
    {
        Registry.register(BuiltInRegistries.MOB_EFFECT,
            LFC.id("thirst"), new ThirstEffect(MobEffectCategory.HARMFUL, 0x9DADD1));
        SurvivalFood.register();
        SurvivalGrain.register();
        SurvivalNutrition.register();
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.tickRateManager().runsNormally())
            {
                for (ServerPlayer player : server.getPlayerList().getPlayers()) tick(player);
            }
        });
        PayloadTypeRegistry.serverboundPlay().register(Drink.TYPE, StreamCodec.unit(new Drink()));
        ServerPlayNetworking.registerGlobalReceiver(Drink.TYPE, (packet, context) -> drink(context.player()));
    }

    public static boolean isRotten(ServerLevel level, ItemStack stack)
    {
        final SurvivalFood.Profile profile = SurvivalFood.profile(stack);
        return profile != null && stack.getOrDefault(SurvivalFood.TYPE, SurvivalFood.UNDATED)
            .remaining(profile, CalendarSystem.playerTicks(level)) <= 0;
    }

    public static void setPreserved(ServerLevel level, ItemStack stack, boolean preserved)
    {
        final long now = CalendarSystem.playerTicks(level);
        SurvivalFood.date(stack, now);
        final SurvivalFood food = stack.get(SurvivalFood.TYPE);
        if (food == null || food.creationDate() < 0 || (food.sealedAt() >= 0) == preserved) return;
        // The preserved trait halves the decay rate for the time spent in the sealed vessel.
        stack.set(SurvivalFood.TYPE, preserved ? new SurvivalFood(food.creationDate(), now)
            : new SurvivalFood(food.creationDate() + (now - food.sealedAt()) / 2));
    }

    public static float cookingTemperature(ItemStack input)
    {
        final SurvivalFood.Profile food = SurvivalFood.profile(input);
        return food == null ? Float.POSITIVE_INFINITY : food.cookingTemperature();
    }

    public static ItemStack cook(ServerLevel level, ItemStack input, float temperature)
    {
        final SurvivalFood.Profile food = SurvivalFood.profile(input);
        if (food == null || food.cooked() == null || temperature < food.cookingTemperature() || isRotten(level, input)) return ItemStack.EMPTY;
        final ItemStack result = new ItemStack(BuiltInRegistries.ITEM.getOptional(food.cooked()).orElseThrow());
        return copyAge(level, input, result);
    }

    public static ItemStack copyAge(ServerLevel level, ItemStack input, ItemStack output)
    {
        return copyAge(CalendarSystem.playerTicks(level), input, output);
    }

    static ItemStack copyAge(long now, ItemStack input, ItemStack output)
    {
        final SurvivalFood.Profile before = SurvivalFood.profile(input);
        final SurvivalFood.Profile after = SurvivalFood.profile(output);
        final long start = input.getOrDefault(SurvivalFood.TYPE, SurvivalFood.UNDATED).creationDate();
        if (before != null && after != null && before.decay() > 0 && after.decay() > 0)
        {
            final long created = start < 0 ? start : SurvivalFood.rounded(Math.max(0, now - (long) ((now - start) * (double) before.decay() / after.decay())));
            output.set(SurvivalFood.TYPE, new SurvivalFood(created));
            SurvivalFood.date(output, now);
        }
        return output;
    }

    public static float thirst(Player player)
    {
        return ((AttachmentTarget) player).getAttachedOrElse(THIRST, 100f);
    }

    public static void hydrate(ServerPlayer player, float amount)
    {
        final float old = thirst(player);
        final float value = Math.clamp(old + amount, 0f, 100f);
        if (old != value) ((AttachmentTarget) player).setAttached(THIRST, value);
    }

    static boolean facingWater(Player player)
    {
        return player.isAlive() && !player.isSpectator() && player.getMainHandItem().isEmpty() && !player.isUsingItem()
            && player.pick(player.blockInteractionRange(), 1f, true) instanceof BlockHitResult hit
            && hit.getType() == HitResult.Type.BLOCK && player.level().getFluidState(hit.getBlockPos()).isSourceOfType(Fluids.WATER);
    }

    static void drinkWater(ServerPlayer player, int amount)
    {
        final Drinkable water = Drinkable.get(Fluids.WATER);
        if (water != null) water.onDrink(player, amount);
        else hydrate(player, amount / 25f * SurvivalFood.PROFILES.get(Items.POTION).water());
    }

    private static void drink(ServerPlayer player)
    {
        final AttachmentTarget data = (AttachmentTarget) player;
        final long now = CalendarSystem.playerTicks(player.level());
        if (thirst(player) >= 100 || now <= data.getAttachedOrElse(LAST_DRINK, -11L) + 10 || !facingWater(player)) return;
        data.setAttached(LAST_DRINK, now);
        // The upstream hand-drinking path passes 100 mB to a 25 mB drinkable definition.
        drinkWater(player, 100);
        player.level().playSound(null, player, SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 1f, 1f);
    }

    static float overheat(Player player)
    {
        return ((AttachmentTarget) player).getAttachedOrElse(OVERHEAT, 0f);
    }

    private static void tick(ServerPlayer player)
    {
        if (!player.isAlive()) return;
        final AttachmentTarget data = (AttachmentTarget) player;
        final ServerLevel level = player.level();
        if (player.tickCount % 20 == 0)
        {
            SurvivalNutrition.updateHealth(player);
            final long ticks = CalendarSystem.playerTicks(level);
            data.setAttached(FOOD_CLOCK, ticks);
            final var inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++)
            {
                final ItemStack stack = inventory.getItem(slot);
                SurvivalFood.date(stack, ticks);
                final HeatComponent heat = stack.get(HeatComponent.TYPE);
                if (heat != null && heat.temperature(level.getGameTime()) <= 0) stack.remove(HeatComponent.TYPE);
            }
        }
        if (player.isCreative() || player.isSpectator()) return;

        player.causeFoodExhaustion(PASSIVE_EXHAUSTION);
        final var food = player.getFoodData();
        final float reserve = food.getFoodLevel() + food.getSaturationLevel();
        final Float last = data.getAttached(LAST_FOOD);
        if (player.tickCount % 20 == 0 || last == null || last > reserve)
        {
            final float heat = level.dimension() == Level.OVERWORLD
                ? Math.clamp((SurvivalClimate.temperature(level, player.blockPosition()) - 22f) / 12f, 0f, 1f) : 0;
            if (overheat(player) != heat) data.setAttached(OVERHEAT, heat);
        }
        if (last != null && last > reserve)
        {
            // A vanilla exhaustion cycle consumes one saturation or hunger point.
            hydrate(player, -5f * (1f + 0.4f * overheat(player)));
        }
        if (last == null || last != reserve) data.setAttached(LAST_FOOD, reserve);
        if (player.getXRot() <= -80 && level.isRainingAt(player.blockPosition().above()))
            hydrate(player, 5f / 24f);

        final float water = thirst(player);
        if (player.tickCount % 100 == 0 && water < 20 && level.getDifficulty() != Difficulty.PEACEFUL)
        {
            final int severity = water < 10 ? 1 : 0;
            player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 160, severity, false, false));
            player.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 160, severity, false, false));
            if (water <= 0) player.hurtServer(level, level.damageSources().starve(), 1f);
        }
    }

    record Drink() implements CustomPacketPayload
    {
        static final Type<Drink> TYPE = new Type<>(LFC.id("drink"));

        @Override
        public Type<Drink> type()
        {
            return TYPE;
        }
    }
}

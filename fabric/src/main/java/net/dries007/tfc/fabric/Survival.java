/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import net.dries007.tfc.fabric.common.effect.ThirstEffect;
import net.dries007.tfc.fabric.common.component.food.FoodData;
import net.dries007.tfc.fabric.util.data.Drinkable;
import net.dries007.tfc.fabric.config.SurvivalConfig;

public final class Survival
{
    private static final float PASSIVE_EXHAUSTION = 20 * 4f / (2.5f * CalendarDate.DAY);
    private static final AttachmentType<Float> THIRST = AttachmentRegistry.create(LFC.id("thirst"),
        builder -> builder.persistent(Codec.floatRange(0, 100)).syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.targetOnly()));
    private static final AttachmentType<Long> INTOXICATION = AttachmentRegistry.create(LFC.id("intoxication"),
        builder -> builder.persistent(Codec.LONG).syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));
    private static final AttachmentType<Integer> INTOXICATION_MAX = AttachmentRegistry.create(LFC.id("intoxication_max"),
        builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));
    private static final AttachmentType<Long> LAST_DRINK = AttachmentRegistry.create(LFC.id("last_drink"),
        builder -> builder.persistent(Codec.LONG).syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));
    private static final AttachmentType<Float> OVERHEAT = AttachmentRegistry.create(LFC.id("overheat"),
        builder -> builder.syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.targetOnly()));
    static final AttachmentType<Long> FOOD_CLOCK = AttachmentRegistry.create(LFC.id("food_clock"),
        builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));
    private static final AttachmentType<Boolean> VANILLA_MILK = AttachmentRegistry.create(LFC.id("vanilla_milk_setting"),
        builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

    public static boolean vanillaMilk(LivingEntity entity)
    {
        return entity.level().isClientSide() && entity instanceof Player player
            ? ((AttachmentTarget) player).getAttachedOrElse(VANILLA_MILK, false) : SurvivalConfig.get().vanillaMilk();
    }
    private static void syncMilkSetting(ServerPlayer player)
    {
        AttachmentTarget target = (AttachmentTarget) player;
        boolean setting = SurvivalConfig.get().vanillaMilk();
        if (!Boolean.valueOf(setting).equals(target.getAttached(VANILLA_MILK))) target.setAttached(VANILLA_MILK, setting);
    }


    private static final AttachmentType<CompoundTag> LEGACY_PLAYER =
        AttachmentRegistry.createPersistent(LFC.id("legacy_player_food"), CompoundTag.CODEC);

    /** Migrate PlayerInfo once, keeping unknown add-on fields in the original compound. */
    public static void importPlayer(ServerPlayer player, ValueInput input)
    {
        final AttachmentTarget target = (AttachmentTarget) player;
        if (target.hasAttached(LEGACY_PLAYER)) return;
        input.read("tfc:food", CompoundTag.CODEC).ifPresent(tag -> {
            final CompoundTag existing = input.read("fabric:attachments", CompoundTag.CODEC).orElseGet(CompoundTag::new);
            if (existing.contains("tfc:legacy_player_food")) return;
            target.setAttached(LEGACY_PLAYER, tag.copy());
            if (!existing.contains("tfc:thirst") && !target.hasAttached(THIRST))
                tag.getFloat("thirst").filter(Float::isFinite).ifPresent(v -> target.setAttached(THIRST, Math.clamp(v, 0f, 100f)));
            if (!existing.contains("tfc:last_drink") && !target.hasAttached(LAST_DRINK))
                tag.getLong("lastDrinkTick").ifPresent(v -> target.setAttached(LAST_DRINK, v));
            if (!existing.contains("tfc:intoxication") && !target.hasAttached(INTOXICATION))
                tag.getLong("intoxication").ifPresent(v -> target.setAttached(INTOXICATION, v));
            if (!existing.contains("tfc:chisel_mode"))
                tag.getString("chiselMode").ifPresent(v -> OreChisel.importMode(target, v));
            if (!existing.contains("tfc:meal_snapshots") && !existing.contains("tfc:meals") && tag.contains("nutrition"))
                FoodData.LIST_CODEC.parse(NbtOps.INSTANCE, tag.get("nutrition"))
                    .resultOrPartial(error -> LFC.LOGGER.warn("Saved nutrition needs manual review: {}", error))
                    .ifPresent(meals -> SurvivalNutrition.importMeals(target, meals));
        });
    }

    public static void register()
    {
        Registry.register(BuiltInRegistries.MOB_EFFECT,
            LFC.id("thirst"), new ThirstEffect(MobEffectCategory.HARMFUL, 0x9DADD1));
        Registry.register(BuiltInRegistries.MOB_EFFECT, LFC.id("exhausted"), new ExhaustedEffect());
        SurvivalBurden.register();
        FoodDecayConfig.register();
        SurvivalFood.register();
        SurvivalGrain.register();
        SurvivalNutrition.register();
        SurvivalPlayerCommands.register();
        SurvivalClimate.register();
        ServerLifecycleEvents.SERVER_STARTING.register(server -> SurvivalConfig.load());
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (!SurvivalConfig.get().forceGameRules()) return;
            final GameRules rules = server.getGameRules();
            rules.set(GameRules.NATURAL_HEALTH_REGENERATION, false, server);
            rules.set(GameRules.SPAWN_PHANTOMS, false, server);
            rules.set(GameRules.SPAWN_PATROLS, false, server);
            rules.set(GameRules.SPAWN_WANDERING_TRADERS, false, server);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.tickRateManager().runsNormally())
            {
                for (ServerPlayer player : server.getPlayerList().getPlayers()) tick(player);
            }
        });
        PayloadTypeRegistry.serverboundPlay().register(Drink.TYPE, StreamCodec.unit(new Drink()));
        ServerPlayNetworking.registerGlobalReceiver(Drink.TYPE, (packet, context) -> drink(context.player()));
        PayloadTypeRegistry.serverboundPlay().register(StackFood.TYPE, StackFood.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(StackFood.TYPE, (packet, context) -> stackFood(context.player(), packet.slotIndex()));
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
        if (food == null) return;
        final var upstreamTrait = LFC.id("preserved");
        if (food.traits().contains(upstreamTrait))
        {
            if (!preserved)
            {
                final List<net.minecraft.resources.Identifier> traits = new ArrayList<>(food.traits());
                traits.remove(upstreamTrait);
                long start = food.creationDate();
                if (start == -1 || start == -2 || start == -3) start = SurvivalFood.rounded(now);
                final long date = start == SurvivalFood.ROTTEN ? SurvivalFood.ROTTEN
                    : (long) (now - ((double) now - start) * FoodDecayConfig.trait(upstreamTrait, FoodDecayConfig.current()));
                stack.set(SurvivalFood.TYPE, new SurvivalFood(date, food.sealedAt(), traits, food.food(), food.sealedModifier()));
            }
            return;
        }
        if (!preserved && food.creationDate() == SurvivalFood.ROTTEN && food.sealedAt() >= 0)
        {
            stack.set(SurvivalFood.TYPE, food.withDate(SurvivalFood.ROTTEN, -1));
            return;
        }
        if (food.creationDate() == SurvivalFood.ROTTEN || (food.sealedAt() >= 0) == preserved) return;
        long start = food.creationDate();
        if (start == -1 || start == -2 || start == -3) start = SurvivalFood.rounded(now);
        stack.set(SurvivalFood.TYPE, preserved ? food.withDate(start, now)
            : food.withDate((long) (now - food.effectiveAge(now, start, FoodDecayConfig.trait(upstreamTrait, FoodDecayConfig.current()))), -1));
    }

    public static ItemStack resetFood(ServerLevel level, ItemStack stack)
    {
        final SurvivalFood food = stack.get(SurvivalFood.TYPE);
        if (food != null)
        {
            final long now = CalendarSystem.playerTicks(level);
            stack.set(SurvivalFood.TYPE, food.withDate(SurvivalFood.rounded(now), food.sealedAt() >= 0 ? now : -1));
        }
        return stack;
    }

    public static ItemStack roundCreationDate(ItemStack stack)
    {
        final SurvivalFood food = stack.get(SurvivalFood.TYPE);
        if (food != null && food.creationDate() != -1 && food.creationDate() != -2 &&
            food.creationDate() != -3 && food.creationDate() != SurvivalFood.ROTTEN)
            stack.set(SurvivalFood.TYPE, food.withDate(SurvivalFood.rounded(food.creationDate()), food.sealedAt()));
        return stack;
    }

    public static boolean hasTrait(ItemStack stack, net.minecraft.resources.Identifier trait)
    {
        final SurvivalFood food = stack.get(SurvivalFood.TYPE);
        return food != null && (food.traits().contains(trait) ||
            (trait.equals(LFC.id("preserved")) && food.sealedAt() >= 0));
    }

    public static ItemStack applyTrait(ServerLevel level, ItemStack stack, net.minecraft.resources.Identifier trait)
    {
        if (hasTrait(stack, trait)) return stack;
        return SurvivalFoodTraits.change(CalendarSystem.playerTicks(level), stack, trait, true);
    }

    public static ItemStack removeTrait(ServerLevel level, ItemStack stack, net.minecraft.resources.Identifier trait)
    {
        final SurvivalFood food = stack.get(SurvivalFood.TYPE);
        if (food != null && food.sealedAt() >= 0 && trait.equals(LFC.id("preserved")))
        {
            setPreserved(level, stack, false);
            return stack;
        }
        return SurvivalFoodTraits.change(CalendarSystem.playerTicks(level), stack, trait, false);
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
        return SurvivalFreshness.copyAge(now, input, output);
    }

    static ItemStack copyAgeFromAll(long now, List<ItemStack> inputs, ItemStack output)
    {
        return SurvivalFreshness.copyAgeFromAll(now, inputs, output);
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

    public static long lastDrinkTick(Player player)
    {
        return ((AttachmentTarget) player).getAttachedOrElse(LAST_DRINK, Long.MIN_VALUE);
    }

    public static long intoxicationExpiry(Player player)
    {
        return ((AttachmentTarget) player).getAttachedOrElse(INTOXICATION, Long.MIN_VALUE);
    }

    public static int maxIntoxicationTicks(Player player)
    {
        return ((AttachmentTarget) player).getAttachedOrElse(INTOXICATION_MAX, 43200);
    }

    public static void eat(ServerPlayer player, FoodData food)
    {
        hydrate(player, food.water());
        {

            final long now = CalendarSystem.playerTicks(player.level());
            final long expiry = Math.max(now, intoxicationExpiry(player));
            final long limit = now > Long.MAX_VALUE - SurvivalConfig.get().maxIntoxicationTicks()
                ? Long.MAX_VALUE : now + SurvivalConfig.get().maxIntoxicationTicks();
            long next;
            try { next = Math.addExact(expiry, food.intoxication()); }
            catch (ArithmeticException e) { next = food.intoxication() < 0 ? Long.MIN_VALUE : Long.MAX_VALUE; }
            ((AttachmentTarget) player).setAttached(INTOXICATION, Math.min(limit, next));
        }
        SurvivalNutrition.record(player, food);
        if (food.hunger() > 0)
            player.getFoodData().eat(food.hunger(), food.saturation() / (2f * food.hunger()));
        SurvivalNutrition.updateScores(player);
        float total = 0f;
        for (float value : SurvivalNutrition.scores(player)) total += value;
        if (total / SurvivalNutrition.NAMES.length >= 0.999f) StoneAdvancements.generic(player, "full_nutrition");
    }

    private static BlockHitResult facingSource(Player player)
    {
        if (!player.isAlive() || player.isSpectator() || !player.getMainHandItem().isEmpty() || player.isUsingItem()) return null;
        if (!(player.pick(player.blockInteractionRange(), 1f, true) instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return null;
        final FluidState fluid = player.level().getFluidState(hit.getBlockPos());
        final Drinkable drinkable = fluid.isSource() ? Drinkable.get(fluid.getType()) : null;
        return drinkable != null && mayDrink(player, drinkable) ? hit : null;
    }

    static boolean mayDrink(Player player, Drinkable drinkable)
    {
        return thirst(player) < 100f || drinkable.food().water() == 0f || drinkable.mayDrinkWhenFull();
    }

    static boolean facingWater(Player player)
    {
        return facingSource(player) != null;
    }

    static void drinkWater(ServerPlayer player, int amount)
    {
        final Drinkable water = Drinkable.get(Fluids.WATER);
        if (water != null) water.onDrink(player, amount);
    }

    private static void drink(ServerPlayer player)
    {
        final AttachmentTarget data = (AttachmentTarget) player;
        final long now = CalendarSystem.playerTicks(player.level());
        final BlockHitResult hit = facingSource(player);
        if (now <= data.getAttachedOrElse(LAST_DRINK, -11L) + 10 || hit == null) return;
        final ServerLevel level = player.level();
        final var pos = hit.getBlockPos();
        final var state = level.getBlockState(pos);
        final Drinkable drinkable = Drinkable.get(state.getFluidState().getType());
        if (drinkable == null || !mayDrink(player, drinkable)) return;
        data.setAttached(LAST_DRINK, now);
        drinkable.onDrink(player, 100);
        level.playSound(null, pos, SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 1f, 1f);
        if (drinkable.consumeChance() > 0 && level.getRandom().nextFloat() < drinkable.consumeChance()
            && level.mayInteract(player, pos) && state.getBlock() instanceof BucketPickup pickup)
            pickup.pickupBlock(player, level, pos, state);
    }

    static void stackFood(ServerPlayer player, int index)
    {
        if (!player.canInteractWithLevel()) return;
        if (!(player.containerMenu instanceof InventoryMenu menu) || index < 0 || index >= menu.slots.size()) return;
        final Slot targetSlot = menu.getSlot(index);
        if (targetSlot instanceof ResultSlot || !targetSlot.mayPickup(player)) return;
        final ItemStack target = targetSlot.getItem();
        final SurvivalFood food = target.get(SurvivalFood.TYPE);
        if (target.isEmpty() || food == null || !targetSlot.mayPlace(target) || isRotten(player.level(), target)) return;
        int remaining = Math.min(target.getMaxStackSize(), targetSlot.getMaxStackSize(target)) - target.getCount();
        if (remaining <= 0) return;
        final List<Slot> candidates = new ArrayList<>();
        for (Slot slot : menu.slots)
        {
            if (slot == targetSlot || slot instanceof ResultSlot || !slot.mayPickup(player)) continue;
            final ItemStack stack = slot.getItem();
            final SurvivalFood other = stack.get(SurvivalFood.TYPE);
            if (other == null || isRotten(player.level(), stack)) continue;
            if (SurvivalFoodStacking.compatible(target, stack)) candidates.add(slot);
        }
        candidates.sort(Comparator.comparingInt(slot -> slot.getItem().getCount()));
        long oldest = food.creationDate();
        for (Slot slot : candidates)
        {
            if (remaining <= 0) break;
            final ItemStack stack = slot.getItem();
            final SurvivalFood other = stack.get(SurvivalFood.TYPE);
            final int moved = Math.min(remaining, stack.getCount());
            oldest = Math.min(oldest, other.creationDate());
            stack.shrink(moved);
            target.grow(moved);
            remaining -= moved;
            slot.setChanged();
        }
        if (target.getCount() > 0 && oldest != food.creationDate())
            target.set(SurvivalFood.TYPE, food.withDate(oldest, food.sealedAt()));
        targetSlot.setChanged();
        menu.slotsChanged(menu.getCraftSlots());
        menu.broadcastChanges();
    }

    public record StackFood(int slotIndex) implements CustomPacketPayload
    {
        public static final Type<StackFood> TYPE = new Type<>(LFC.id("stack_food"));
        public static final StreamCodec<io.netty.buffer.ByteBuf, StackFood> CODEC = ByteBufCodecs.VAR_INT.map(StackFood::new, StackFood::slotIndex);
        @Override public Type<StackFood> type() { return TYPE; }
    }

    static float overheat(Player player)
    {
        return ((AttachmentTarget) player).getAttachedOrElse(OVERHEAT, 0f);
    }

    static void sleepExhaustion(ServerLevel level, long ticks)
    {
        final float exhaustion = ticks * (PASSIVE_EXHAUSTION / 0.4f) * SurvivalConfig.get().passiveExhaustion();
        for (ServerPlayer player : level.players()) player.causeFoodExhaustion(exhaustion);
    }

    public static float scaleDamage(Player player, float amount)
    {
        return amount == Float.MAX_VALUE || player.isCreative() || player.isSpectator()
            ? amount : amount / SurvivalNutrition.healthMultiplier(player);
    }

    private static <T> void copyAttachment(AttachmentTarget source, AttachmentTarget target, AttachmentType<T> type, boolean keep)
    {
        final T value = keep ? source.getAttached(type) : null;
        if (value == null) target.removeAttached(type); else target.setAttached(type, value);
    }

    static void copyForRespawn(ServerPlayer oldPlayer, ServerPlayer newPlayer, boolean alive)
    {
        final AttachmentTarget source = (AttachmentTarget) oldPlayer, target = (AttachmentTarget) newPlayer;
        copyAttachment(source, target, THIRST, alive);
        copyAttachment(source, target, INTOXICATION, alive);
        copyAttachment(source, target, LAST_DRINK, alive);
        final CompoundTag legacy = source.getAttached(LEGACY_PLAYER);
        if (legacy != null) target.setAttached(LEGACY_PLAYER, legacy.copy());
        target.removeAttached(OVERHEAT);
        target.removeAttached(FOOD_CLOCK);
    }

    static void refreshPlayer(ServerPlayer player)
    {
        final AttachmentTarget data = (AttachmentTarget) player;
        SurvivalNutrition.updateHealth(player);
        FoodDecayConfig.sync(player);
        syncMilkSetting(player);
        SurvivalClimate.sync(player);
        data.setAttached(FOOD_CLOCK, CalendarSystem.playerTicks(player.level()));
        data.setAttached(INTOXICATION_MAX, SurvivalConfig.get().maxIntoxicationTicks());
    }

    public static void prepareFoodTick(ServerPlayer player)
    {
        if (!player.isAlive() || player.isCreative() || player.isSpectator()) return;
        if (player.level().getDifficulty() == Difficulty.PEACEFUL && SurvivalConfig.get().peacefulRecovery())
        {
            final var food = player.getFoodData();
            if (player.tickCount % 20 == 0 && player.getHealth() < player.getMaxHealth()) player.heal(1f);
            if (player.tickCount % 10 == 0)
            {
                if (food.needsFood()) food.setFoodLevel(food.getFoodLevel() + 1);
                hydrate(player, 5f);
            }
        }
        else
        {
            player.causeFoodExhaustion(PASSIVE_EXHAUSTION / 0.4f * SurvivalConfig.get().passiveExhaustion());
        }
    }

    public static void afterFoodTick(ServerPlayer player)
    {
        if (!player.isAlive() || player.isCreative() || player.isSpectator()) return;
        final var food = player.getFoodData();
        SurvivalNutrition.updateScores(player);
        if (player.tickCount % 10 == 0 && player.getHealth() < player.getMaxHealth() && food.getFoodLevel() >= 4 && thirst(player) > 20)
        {
            final float foodBonus = (food.getFoodLevel() - 4f) / 16f;
            final float waterBonus = (thirst(player) - 20f) / 80f;
            player.heal((1f + foodBonus + waterBonus) * 0.004f * SurvivalConfig.get().naturalRegeneration());
        }
    }

    public static void beforeFoodTick(ServerPlayer player, float exhaustion)
    {
        if (player.getAbilities().invulnerable || exhaustion < 4f
            || (player.level().getDifficulty() == Difficulty.PEACEFUL && SurvivalConfig.get().peacefulRecovery())) return;
        final ServerLevel level = player.level();
        final float heat = SurvivalConfig.get().thirstOverheating()
            ? Math.clamp((SurvivalClimate.temperature(level, player.blockPosition()) - 22f) / 12f, 0f, 1f) : 0;
        final AttachmentTarget data = (AttachmentTarget) player;
        if (overheat(player) != heat) data.setAttached(OVERHEAT, heat);
        hydrate(player, -SurvivalConfig.get().thirstModifier() * (1f + 0.4f * heat));
        if (level.getDifficulty() == Difficulty.PEACEFUL && player.getFoodData().getSaturationLevel() <= 0)
            player.getFoodData().setFoodLevel(Math.max(0, player.getFoodData().getFoodLevel() - (exhaustion > 4f ? 2 : 1)));
    }

    private static void tick(ServerPlayer player)
    {
        if (!player.isAlive()) return;
        final AttachmentTarget data = (AttachmentTarget) player;
        final ServerLevel level = player.level();
        if (player.tickCount % 20 == 0)
        {
            SurvivalNutrition.updateHealth(player);
            if (data.getAttachedOrElse(INTOXICATION_MAX, -1) != SurvivalConfig.get().maxIntoxicationTicks())
                data.setAttached(INTOXICATION_MAX, SurvivalConfig.get().maxIntoxicationTicks());
            FoodDecayConfig.sync(player);
            syncMilkSetting(player);
            SurvivalClimate.sync(player);
            final long ticks = CalendarSystem.playerTicks(level);
            data.setAttached(FOOD_CLOCK, ticks);
            final var inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++)
            {
                final ItemStack stack = inventory.getItem(slot);
                SurvivalFood.date(stack, ticks);
                final HeatComponent heat = stack.get(HeatComponent.TYPE);
                if (heat != null) heat.update(stack, ticks);
            }
        }
        if (player.isCreative() || player.isSpectator()) return;

        if (player.tickCount % 20 == 0)
        {
            final float heat = SurvivalConfig.get().thirstOverheating()
                ? Math.clamp((SurvivalClimate.temperature(level, player.blockPosition()) - 22f) / 12f, 0f, 1f) : 0;
            if (overheat(player) != heat) data.setAttached(OVERHEAT, heat);
        }
        if (player.getXRot() <= -80 && level.isRainingAt(player.blockPosition().above()))
            hydrate(player, SurvivalConfig.get().rainThirst());

        final float water = thirst(player);
        if (player.tickCount % 100 == 0 && water < 20 && level.getDifficulty() != Difficulty.PEACEFUL && !player.getAbilities().invulnerable)
        {
            final int severity = water < 10 ? 1 : 0;
            player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 160, severity, false, false));
            player.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 160, severity, false, false));
            if (water <= 0)
            {
                final var type = ResourceKey.create(Registries.DAMAGE_TYPE, LFC.id("dehydration"));
                player.hurtServer(level, new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(type)), 1f);
            }
        }
    }

    private static final class ExhaustedEffect extends MobEffect
    {
        private ExhaustedEffect()
        {
            super(MobEffectCategory.HARMFUL, 0x667A25);
        }

        @Override
        public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier)
        {
            if (entity instanceof Player player) player.causeFoodExhaustion(PASSIVE_EXHAUSTION / 0.4f * 20f * 0.25f * SurvivalConfig.get().passiveExhaustion());
            return true;
        }

        @Override
        public boolean shouldApplyEffectTickThisTick(int duration, int amplifier)
        {
            return duration % 20 == 0;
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

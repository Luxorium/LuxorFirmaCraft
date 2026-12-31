/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.ConsumableListener;
import net.minecraft.world.level.Level;

import net.dries007.tfc.fabric.common.component.food.FoodData;
import net.dries007.tfc.fabric.common.component.food.FoodDefinition;

public record SurvivalFood(long creationDate, long sealedAt) implements ConsumableListener
{
    private static final Map<Item, Profile> DEFAULTS = new HashMap<>();
    static volatile Map<Item, Profile> PROFILES = Map.of();
    static final long ROTTEN = -4;
    static final int WINDOW = 6 * 1_200;
    static final SurvivalFood UNDATED = new SurvivalFood(-1);
    static final DataComponentType<SurvivalFood> TYPE = DataComponentType.<SurvivalFood>builder()
        .persistent(RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("creation_date").forGetter(SurvivalFood::creationDate),
            Codec.LONG.optionalFieldOf("sealed_at", -1L).forGetter(SurvivalFood::sealedAt)
        ).apply(instance, SurvivalFood::new)))
        .networkSynchronized(StreamCodec.composite(ByteBufCodecs.VAR_LONG, SurvivalFood::creationDate,
            ByteBufCodecs.VAR_LONG, SurvivalFood::sealedAt, SurvivalFood::new)).build();

    SurvivalFood(long creationDate)
    {
        this(creationDate, -1);
    }

    // The listener applies the TFC hunger and saturation values only for fresh food.
    private static final FoodProperties EDIBLE = new FoodProperties(0, 0, false);

    static void register()
    {
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LFC.id("food"), TYPE);
        try (var reader = new InputStreamReader(Objects.requireNonNull(Survival.class.getResourceAsStream("/tfc/survival/food.json")), StandardCharsets.UTF_8))
        {
            JsonParser.parseReader(reader).getAsJsonObject().entrySet().forEach(entry -> {
                final Identifier id = Identifier.parse(entry.getKey());
                final JsonObject json = entry.getValue().getAsJsonObject();
                final Profile profile = new Profile((int) number(json, "hunger"), number(json, "saturation"), number(json, "water"),
                    number(json, "decay_modifier"), new float[]{number(json, "grain"), number(json, "fruit"),
                        number(json, "vegetables"), number(json, "protein"), number(json, "dairy")},
                    json.has("cooked") ? Identifier.parse(json.get("cooked").getAsString()) : null,
                    json.has("temperature") ? number(json, "temperature") : Float.POSITIVE_INFINITY);
                final Item item = id.getNamespace().equals(LFC.MOD_ID)
                    ? LFC.item(id.getPath(), props -> new Item(props.food(EDIBLE).component(TYPE, UNDATED)))
                    : BuiltInRegistries.ITEM.getOptional(id).orElseThrow(() -> new IllegalArgumentException(entry.getKey()));
                DEFAULTS.put(item, profile);
            });
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
        refresh(java.util.List.of());
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof ItemEntity drop && PROFILES.containsKey(drop.getItem().getItem()))
            {
                final ItemStack dated = drop.getItem().copy();
                date(dated, CalendarSystem.playerTicks(level));
                if (!ItemStack.matches(dated, drop.getItem())) drop.setItem(dated);
            }
        });
        DefaultItemComponentEvents.MODIFY.register(context -> context.modify(PROFILES.keySet(), (builder, item) -> {
            builder.set(TYPE, UNDATED);
            if (item != Items.MILK_BUCKET && item != Items.POTION && item != Items.EGG)
            {
                builder.set(DataComponents.FOOD, EDIBLE);
            }
        }));
    }

    public static void refresh(Collection<FoodDefinition> definitions)
    {
        final Map<Item, Profile> values = new HashMap<>(DEFAULTS);
        for (FoodDefinition definition : definitions)
        {
            final FoodData food = definition.food();
            definition.ingredient().items().forEach(holder -> values.computeIfPresent(holder.value(),
                (item, previous) -> profile(food, previous)));
        }
        values.computeIfPresent(Items.MILK_BUCKET, (item, previous) -> profile(FoodData.MILK, previous));
        PROFILES = Map.copyOf(values);
    }

    private static Profile profile(FoodData food, Profile previous)
    {
        return new Profile(food.hunger(), food.saturation(), food.water(), food.decayModifier(),
            food.nutrients(), previous.cooked, previous.cookingTemperature);
    }

    private static float number(JsonObject json, String key)
    {
        if (!json.has(key)) return 0;
        return "infinity".equals(json.get(key).getAsString()) ? Float.POSITIVE_INFINITY : json.get(key).getAsFloat();
    }

    static long rounded(long tick)
    {
        return ((tick - 1) / WINDOW + 1) * WINDOW;
    }

    static void date(ItemStack stack, long ticks)
    {
        final Profile profile = PROFILES.get(stack.getItem());
        if (profile == null || profile.decay <= 0) return;
        final SurvivalFood food = stack.getOrDefault(TYPE, UNDATED);
        if (food.creationDate == -1)
        {
            stack.set(TYPE, new SurvivalFood(rounded(ticks)));
        }
        else if (food.creationDate >= 0 && food.remaining(profile, ticks) <= 0)
        {
            stack.set(TYPE, new SurvivalFood(ROTTEN));
        }
    }

    long remaining(Profile profile, long ticks)
    {
        if (creationDate == ROTTEN) return 0;
        if (creationDate < 0 || profile.decay <= 0) return Long.MAX_VALUE;
        final long left = profile.lifetime() - (ticks - creationDate);
        return sealedAt >= 0 ? 2 * left + (ticks - sealedAt) : left;
    }

    static Profile profile(ItemStack stack)
    {
        if (stack.is(Items.POTION) && !stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(Potions.WATER))
            return null;
        return PROFILES.get(stack.getItem());
    }

    @Override
    public void onConsume(Level level, LivingEntity entity, ItemStack stack, Consumable consumable)
    {
        if (!(entity instanceof ServerPlayer player)) return;
        final Profile profile = profile(stack);
        if (profile == null) return;
        if (remaining(profile, CalendarSystem.playerTicks(player.level())) <= 0)
        {
            if (player.getRandom().nextFloat() < 0.6f)
            {
                player.addEffect(new MobEffectInstance(MobEffects.HUNGER, 1800, 1));
                if (player.getRandom().nextFloat() < 0.15f)
                    player.addEffect(new MobEffectInstance(MobEffects.POISON, 1800));
            }
            return;
        }
        Survival.hydrate(player, profile.water);
        if (stack.is(Items.POTION)) return;
        SurvivalNutrition.record(player, stack.getItem());
        if (profile.hunger > 0)
            player.getFoodData().eat(new FoodProperties(profile.hunger, profile.saturation, false));
    }

    record Profile(int hunger, float saturation, float water, float decay, float[] nutrients, Identifier cooked, float cookingTemperature)
    {
        long lifetime()
        {
            return (long) ((1f / decay) * (22 * CalendarDate.DAY));
        }
    }
}

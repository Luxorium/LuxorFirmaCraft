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
import java.util.ArrayList;
import java.util.stream.Stream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.Objects;
import java.util.Set;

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
import net.dries007.tfc.fabric.config.SurvivalConfig;

public record SurvivalFood(long creationDate, long sealedAt, List<Identifier> traits, Optional<FoodData> food,
                           Optional<Float> sealedModifier) implements ConsumableListener
{
    private static final Map<Item, Profile> DEFAULTS = new HashMap<>();
    private static final Set<Item> INEDIBLE = new HashSet<>();
    static volatile Map<Item, Profile> PROFILES = Map.of();
    private static volatile Map<Item, List<FoodDefinition>> DEFINITIONS = Map.of();
    static final long ROTTEN = -4;
    static final SurvivalFood UNDATED = new SurvivalFood(-1);
    static final DataComponentType<SurvivalFood> TYPE = DataComponentType.<SurvivalFood>builder()
        .persistent(RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("creation_date").forGetter(SurvivalFood::creationDate),
            Codec.LONG.optionalFieldOf("sealed_at", -1L).forGetter(SurvivalFood::sealedAt),
            Identifier.CODEC.listOf().optionalFieldOf("traits", List.of()).forGetter(SurvivalFood::traits),
            FoodData.CODEC.optionalFieldOf("food").forGetter(SurvivalFood::food),
            Codec.FLOAT.optionalFieldOf("sealed_modifier").forGetter(SurvivalFood::sealedModifier)
        ).apply(instance, SurvivalFood::new)))
        .networkSynchronized(StreamCodec.composite(ByteBufCodecs.VAR_LONG, SurvivalFood::creationDate,
            ByteBufCodecs.VAR_LONG, SurvivalFood::sealedAt,
            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), SurvivalFood::traits,
            ByteBufCodecs.optional(FoodData.STREAM_CODEC), SurvivalFood::food,
            ByteBufCodecs.optional(ByteBufCodecs.FLOAT), SurvivalFood::sealedModifier, SurvivalFood::new)).build();

    public SurvivalFood
    {
        traits = List.copyOf(traits);
        food = Objects.requireNonNull(food);
        sealedModifier = Objects.requireNonNull(sealedModifier);
        if (sealedModifier.isPresent() && (Float.isNaN(sealedModifier.get()) || sealedModifier.get() < 0))
            throw new IllegalArgumentException("Invalid preserved-food modifier");
        if (sealedModifier.isPresent() && sealedModifier.get() == .5f) sealedModifier = Optional.empty();
    }

    public SurvivalFood(long creationDate, long sealedAt, List<Identifier> traits, Optional<FoodData> food)
    {
        this(creationDate, sealedAt, traits, food, Optional.empty());
    }

    SurvivalFood(long creationDate)
    {
        this(creationDate, -1, List.of(), Optional.empty());
    }

    SurvivalFood(long creationDate, long sealedAt)
    {
        this(creationDate, sealedAt, List.of(), Optional.empty());
    }

    SurvivalFood withDate(long created, long sealed)
    {
        Optional<Float> factor = sealed < 0 ? Optional.empty()
            : sealed == sealedAt ? sealedModifier : Optional.of(FoodDecayConfig.current().get(4));
        return new SurvivalFood(created, sealed, traits, food, factor);
    }

    double underlyingCreation(long date)
    {
        if (sealedAt < 0) return date;
        float factor = sealedModifier.orElse(.5f); // Existing saved sealed_at entries used the original fixed 0.5 rate.
        return factor == 0f ? 0d : sealedAt - ((double) sealedAt - date) / factor;
    }

    double effectiveAge(long now, long date, float currentPreserved)
    {
        return sealedAt < 0 ? (double) now - date : ((double) now - underlyingCreation(date)) * currentPreserved;
    }

    static float traitModifier(Identifier trait) { return FoodDecayConfig.trait(trait, FoodDecayConfig.current()); }

    boolean hasUnknownTraits()
    {
        return traits.stream().anyMatch(trait -> Float.isNaN(traitModifier(trait)));
    }

    float decay(Profile profile) { return decay(profile, FoodDecayConfig.current()); }
    float decay(Profile profile, List<Float> settings)
    {
        float result = profile.decay() * settings.getFirst();
        for (Identifier trait : traits)
        {
            final float modifier = FoodDecayConfig.trait(trait, settings);
            if (Float.isNaN(modifier) || modifier == 0) return 0;
            result *= modifier;
        }
        return result;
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
                    number(json, "decay_modifier"), (int) number(json, "intoxication"), new float[]{number(json, "grain"), number(json, "fruit"),
                        number(json, "vegetables"), number(json, "protein"), number(json, "dairy")},
                    json.has("cooked") ? Identifier.parse(json.get("cooked").getAsString()) : null,
                    json.has("temperature") ? number(json, "temperature") : Float.POSITIVE_INFINITY);
                final boolean edible = !json.has("edible") || json.get("edible").getAsBoolean();
                final Item item = BuiltInRegistries.ITEM.getOptional(id).orElseGet(() -> {
                    if (!id.getNamespace().equals(LFC.MOD_ID)) throw new IllegalArgumentException(entry.getKey());
                    return LFC.item(id.getPath(), props -> new Item((edible ? props.food(EDIBLE) : props).component(TYPE, UNDATED)));
                });
                if (!edible) INEDIBLE.add(item);
                DEFAULTS.put(item, profile);
            });
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
        final Item pumpkin = LFC.item("pumpkin");
        final Item melon = LFC.item("melon");
        for (Item item : java.util.List.of(pumpkin, melon))
            DEFAULTS.put(item, new Profile(4, 0, 0, 0.5f, 0, new float[5], null, Float.POSITIVE_INFINITY));
        refresh(java.util.List.of());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(started -> server = started);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(stopping -> server = null);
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
            if (!INEDIBLE.contains(item) && item != Items.MILK_BUCKET && item != Items.POTION && item != Items.EGG && item != pumpkin && item != melon)
            {
                builder.set(DataComponents.FOOD, EDIBLE);
            }
        }));
    }

    public static void refresh(Collection<FoodDefinition> definitions)
    {
        final Map<Item, Profile> values = new HashMap<>(DEFAULTS);
        final Map<Item, List<FoodDefinition>> indexed = new HashMap<>();
        for (FoodDefinition definition : definitions)
        {
            definition.ingredient().items().forEach(holder -> {
                final Item item = holder.value();
                indexed.computeIfAbsent(item, ignored -> new ArrayList<>()).add(definition);
                values.compute(item, (ignored, previous) -> profile(definition.food(), previous == null ? EMPTY_PROFILE : previous));
            });
        }
        final Map<Item, List<FoodDefinition>> immutableIndex = new HashMap<>();
        indexed.forEach((item, matches) -> immutableIndex.put(item, List.copyOf(matches)));
        values.computeIfPresent(Items.MILK_BUCKET, (item, previous) -> profile(FoodData.MILK, previous));
        PROFILES = Map.copyOf(values);
        DEFINITIONS = Map.copyOf(immutableIndex);
    }

    private static final Profile EMPTY_PROFILE = new Profile(0, 0, 0, 0, 0, new float[5], null, Float.POSITIVE_INFINITY);

    private static FoodDefinition definition(ItemStack stack)
    {
        for (FoodDefinition definition : DEFINITIONS.getOrDefault(stack.getItem(), List.of()))
        {
            if (definition.ingredient().test(stack)) return definition;
        }
        return null;
    }

    public static boolean blocksConsumption(ItemStack stack)
    {
        final FoodDefinition definition = definition(stack);
        return definition != null ? !definition.edible() : INEDIBLE.contains(stack.getItem());
    }

    public static Stream<ConsumableListener> consumeListeners(ItemStack stack)
    {
        final Stream<ConsumableListener> original = stack.getAllOfType(ConsumableListener.class);
        if (profile(stack) == null || (stack.is(Items.MILK_BUCKET) && SurvivalConfig.get().vanillaMilk())) return original;
        // Keep vanilla consumption sounds and other listeners while using TFC's food values once.
        final Stream<ConsumableListener> adjusted = original.map(listener -> listener instanceof FoodProperties properties
            ? new FoodProperties(0, 0, properties.canAlwaysEat()) : listener);
        return stack.has(TYPE) ? adjusted : Stream.concat(adjusted, Stream.of(UNDATED));
    }

    private static Profile profile(FoodData food, Profile previous)
    {
        return new Profile(food.hunger(), food.saturation(), food.water(), food.decayModifier(), food.intoxication(),
            food.nutrients(), previous.cooked, previous.cookingTemperature);
    }

    private static float number(JsonObject json, String key)
    {
        if (!json.has(key)) return 0;
        return "infinity".equals(json.get(key).getAsString()) ? Float.POSITIVE_INFINITY : json.get(key).getAsFloat();
    }

    static long rounded(long tick)
    {
        final long window = SurvivalConfig.get().foodDecayStackTicks();
        return ((tick - 1) / window + 1) * window;
    }

    private static volatile net.minecraft.server.MinecraftServer server;
    private static boolean dating;

    public static ItemStack creativeDisplay(ItemStack stack)
    {
        final SurvivalFood food = stack.get(TYPE);
        if (food == null || food.creationDate == -1) return stack;
        final ItemStack display = stack.copy();
        display.set(TYPE, food.withDate(-1, -1));
        return display;
    }

    /**
     * Called for every new stack. Only food made by game logic on the server thread is dated. Recipe templates,
     * client previews and stacks that already carry a date are left alone.
     */
    public static void created(ItemStack stack, net.minecraft.core.component.PatchedDataComponentMap components)
    {
        final net.minecraft.server.MinecraftServer running = server;
        if (running == null || dating || !running.isSameThread()) return;
        final SurvivalFood food = components.get(TYPE);
        if (food == null || food.creationDate != -1 || stack.isEmpty()) return;
        dating = true;
        try { date(stack, CalendarSystem.playerTicks(running.overworld())); }
        finally { dating = false; }
    }

    static void date(ItemStack stack, long ticks)
    {
        final Profile profile = profile(stack);
        if (profile == null) return;
        final SurvivalFood food = stack.getOrDefault(TYPE, UNDATED);
        if (food.creationDate == -1)
        {
            stack.set(TYPE, food.withDate(rounded(ticks), food.sealedAt()));
        }
        else if (food.creationDate >= 0 && food.remaining(profile, ticks) <= 0)
        {
            stack.set(TYPE, food.withDate(ROTTEN, -1));
        }
    }

    long remaining(Profile profile, long ticks) { return remaining(profile, ticks, FoodDecayConfig.current()); }
    long remaining(Profile profile, long ticks, List<Float> settings)
    {
        if (creationDate == ROTTEN) return 0;
        final float decay = decay(profile, settings);
        if (creationDate == -1 || creationDate == -2 || creationDate == -3 || decay <= 0) return Long.MAX_VALUE;
        final double lifetime = (22d * CalendarDate.DAY) / decay;
        final float preserved = settings.get(4);
        if (sealedAt >= 0 && preserved == 0) return Long.MAX_VALUE;
        final double left = sealedAt >= 0 ? underlyingCreation(creationDate) + lifetime / preserved - ticks
            : lifetime - ((double) ticks - creationDate);
        return left >= Long.MAX_VALUE ? Long.MAX_VALUE : left <= Long.MIN_VALUE ? Long.MIN_VALUE : (long) left;
    }

    static Profile profile(ItemStack stack)
    {
        if (stack.is(Items.POTION) && !stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(Potions.WATER))
            return null;
        Profile base = DEFAULTS.get(stack.getItem());
        if (base == null && !DEFINITIONS.containsKey(stack.getItem())) base = PROFILES.get(stack.getItem());
        final FoodDefinition definition = definition(stack);
        if (definition != null) base = profile(definition.food(), base == null ? EMPTY_PROFILE : base);
        if (stack.is(Items.MILK_BUCKET) && base != null) base = profile(FoodData.MILK, base);
        final SurvivalFood component = stack.get(TYPE);
        if (component == null || component.food().isEmpty()) return base;
        return profile(component.food().get(), base == null ? EMPTY_PROFILE : base);
    }

    @Override
    public void onConsume(Level level, LivingEntity entity, ItemStack stack, Consumable consumable)
    {
        if (!(entity instanceof ServerPlayer player)) return;
        if (stack.is(Items.MILK_BUCKET) && SurvivalConfig.get().vanillaMilk()) return;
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
            StoneAdvancements.generic(player, "eat_rotten_food");
            return;
        }
        Survival.eat(player, profile.food());
    }

    record Profile(int hunger, float saturation, float water, float decay, int intoxication, float[] nutrients, Identifier cooked, float cookingTemperature)
    {
        FoodData food()
        {
            return new FoodData(hunger, water, saturation, intoxication, nutrients.clone(), decay);
        }

        long lifetime()
        {
            return (long) ((1f / decay) * (22 * CalendarDate.DAY));
        }
    }
}

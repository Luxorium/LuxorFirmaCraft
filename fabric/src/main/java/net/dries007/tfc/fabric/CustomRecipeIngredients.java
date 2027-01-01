/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.recipe.v1.ingredient.CustomIngredient;
import net.fabricmc.fabric.api.recipe.v1.ingredient.CustomIngredientSerializer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.display.SlotDisplay;

/** Fabric serializers corresponding to TFC's custom ingredient types. */
final class CustomRecipeIngredients
{
    private static final Codec<Ingredient> CHILD = Codec.either(Ingredient.CODEC, Codec.PASSTHROUGH).flatXmap(
        value -> value.map(DataResult::success, CustomRecipeIngredients::legacyChild), value -> DataResult.success(Either.left(value)));
    private static final Serializer<And> AND = new Serializer<>("and", CHILD.listOf().fieldOf("children").xmap(And::new, And::children),
        Ingredient.CONTENTS_STREAM_CODEC.apply(ByteBufCodecs.list()).map(And::new, And::children));
    private static final Serializer<Rotten> ROTTEN = new Serializer<>("rotten", MapCodec.unit(Rotten.INSTANCE), StreamCodec.unit(Rotten.INSTANCE));
    private static final Serializer<NotRotten> NOT_ROTTEN = new Serializer<>("not_rotten", MapCodec.unit(NotRotten.INSTANCE), StreamCodec.unit(NotRotten.INSTANCE));
    private static final Codec<Identifier> TRAIT_ID = Identifier.CODEC.validate(id -> FoodTraits.REGISTRY.containsKey(id) ? DataResult.success(id) : DataResult.error(() -> "Unknown food trait: " + id));
    private static final Serializer<HasTrait> HAS_TRAIT = new Serializer<>("has_trait", TRAIT_ID.fieldOf("trait").xmap(HasTrait::new, HasTrait::trait), Identifier.STREAM_CODEC.map(HasTrait::new, HasTrait::trait).cast());
    private static final Serializer<LacksTrait> LACKS_TRAIT = new Serializer<>("lacks_trait", TRAIT_ID.fieldOf("trait").xmap(LacksTrait::new, LacksTrait::trait), Identifier.STREAM_CODEC.map(LacksTrait::new, LacksTrait::trait).cast());
    private static final Codec<Float> POSITIVE = Codec.FLOAT.validate(v -> Float.isFinite(v) && v >= 0 ? DataResult.success(v) : DataResult.error(() -> "Expected a non-negative finite temperature"));
    private static final MapCodec<Heat> HEAT_CODEC = RecordCodecBuilder.<Heat>mapCodec(i -> i.group(
        POSITIVE.optionalFieldOf("min").forGetter(Heat::min), POSITIVE.optionalFieldOf("max").forGetter(Heat::max)
    ).apply(i, Heat::new)).validate(h -> h.min.isPresent() || h.max.isPresent() ? DataResult.success(h) : DataResult.error(() -> "Must have one of min or max"));
    private static final Serializer<Heat> HEAT = new Serializer<>("heat", HEAT_CODEC, StreamCodec.composite(
        ByteBufCodecs.optional(ByteBufCodecs.FLOAT), Heat::min, ByteBufCodecs.optional(ByteBufCodecs.FLOAT), Heat::max, Heat::new));
    private static final MapCodec<FluidContent> FLUID_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Codec.STRING.validate(v -> Identifier.tryParse(v.startsWith("#") ? v.substring(1) : v) != null ? DataResult.success(v) : DataResult.error(() -> "Invalid fluid identifier")).fieldOf("fluid").forGetter(FluidContent::fluid), Codec.intRange(1, Integer.MAX_VALUE).fieldOf("amount").forGetter(FluidContent::amount)
    ).apply(i, FluidContent::new));
    private static final Serializer<FluidContent> FLUID = new Serializer<>("fluid_content", FLUID_CODEC.codec().fieldOf("fluid"), StreamCodec.composite(
        ByteBufCodecs.STRING_UTF8, FluidContent::fluid, ByteBufCodecs.VAR_INT, FluidContent::amount, FluidContent::new));

    private static DataResult<Ingredient> legacyChild(Dynamic<?> input) { return legacyChild(input.getOps(), input); }
    private static <T> DataResult<Ingredient> legacyChild(DynamicOps<T> ops, Dynamic<?> input)
    {
        JsonElement source = input.convert(JsonOps.INSTANCE).getValue();
        return Ingredient.CODEC.parse(ops, JsonOps.INSTANCE.convertTo(ops, normalize(source)));
    }
    private static JsonElement normalize(JsonElement input)
    {
        if (input.isJsonArray()) { JsonArray result = new JsonArray(); for (JsonElement item : input.getAsJsonArray()) result.add(normalize(item)); return result; }
        if (!input.isJsonObject()) return input.deepCopy();
        JsonObject value = input.getAsJsonObject();
        if (value.size() == 1 && value.has("item")) return value.get("item").deepCopy();
        if (value.size() == 1 && value.has("tag")) return new JsonPrimitive("#" + value.get("tag").getAsString());
        JsonObject result = value.deepCopy();
        if (result.has("type") && result.get("type").getAsString().startsWith("tfc:")) result.add("fabric:type", result.remove("type"));
        if (result.has("children") && result.get("children").isJsonArray()) result.add("children", normalize(result.get("children")));
        return result;
    }

    static void register()
    {
        for (var serializer : List.of(AND, ROTTEN, NOT_ROTTEN, HAS_TRAIT, LACKS_TRAIT, HEAT, FLUID)) CustomIngredientSerializer.register(serializer);
        IngredientClock.register();
    }

    private record Serializer<T extends CustomIngredient>(String path, MapCodec<T> codec, StreamCodec<RegistryFriendlyByteBuf, T> stream) implements CustomIngredientSerializer<T>
    {
        @Override public Identifier getIdentifier() { return LFC.id(path); }
        @Override public MapCodec<T> getCodec() { return codec; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, T> getStreamCodec() { return stream; }
    }

    private interface Precise extends CustomIngredient
    {
        default ItemStack displayStack(ItemStack stack) { return stack; }
        @Override default Stream<Holder<Item>> items() { return BuiltInRegistries.ITEM.listElements().map(h -> (Holder<Item>) h).filter(h -> !h.value().getDefaultInstance().isEmpty()); }
        @Override default boolean requiresTesting() { return true; }
        default Stream<ItemStack> examples() { return items().map(h -> displayStack(h.value().getDefaultInstance())); }
        @Override default SlotDisplay display() { return displayOf(examples()); }
    }
    private static SlotDisplay displayOf(Stream<ItemStack> stacks)
    {
        return new SlotDisplay.Composite(stacks.filter(s -> !s.isEmpty()).map(s -> (SlotDisplay)
            new SlotDisplay.ItemStackSlotDisplay(ItemStackTemplate.fromNonEmptyStack(s))).toList());
    }
    private static Stream<ItemStack> examples(Ingredient ingredient)
    {
        if (ingredient.getCustomIngredient() instanceof And nested) return nested.examples();
        if (ingredient.getCustomIngredient() instanceof Precise precise) return precise.examples();
        return ingredient.items().map(h -> h.value().getDefaultInstance());
    }

    private record And(List<Ingredient> children) implements CustomIngredient
    {
        And { children = List.copyOf(children); }
        @Override public boolean test(ItemStack stack) { return !stack.isEmpty() && children.stream().allMatch(c -> c.test(stack)); }
        @Override public Stream<Holder<Item>> items() { return children.isEmpty() ? Stream.empty() : children.getFirst().items(); }
        @Override public boolean requiresTesting() { return true; }
        @Override public CustomIngredientSerializer<?> getSerializer() { return AND; }
        Stream<ItemStack> examples()
        {
            if (children.isEmpty()) return Stream.empty();
            return CustomRecipeIngredients.examples(children.getFirst()).map(stack -> {
                for (int i = 1; i < children.size(); i++) if (children.get(i).getCustomIngredient() instanceof Precise precise) stack = precise.displayStack(stack);
                return stack;
            });
        }
        @Override public SlotDisplay display() { return displayOf(examples()); }
    }
    private static Boolean rotten(ItemStack stack)
    {
        var food = stack.get(SurvivalFood.TYPE); var profile = SurvivalFood.profile(stack);
        if (food == null || profile == null) return false;
        if (food.creationDate() == SurvivalFood.ROTTEN) return true;
        if (food.creationDate() == -1 || food.creationDate() == -2 || food.creationDate() == -3) return false;
        var reading = IngredientClock.now();
        return reading == null ? null : food.remaining(profile, reading.ticks(), reading.decaySettings()) <= 0;
    }
    private enum Rotten implements Precise { INSTANCE;
        public boolean test(ItemStack stack) { return !stack.isEmpty() && Boolean.TRUE.equals(rotten(stack)); }
        public ItemStack displayStack(ItemStack stack) { var food = stack.get(SurvivalFood.TYPE); if (food != null) stack.set(SurvivalFood.TYPE, food.withDate(SurvivalFood.ROTTEN, -1)); return stack; }
        public CustomIngredientSerializer<?> getSerializer() { return ROTTEN; }
    }
    private enum NotRotten implements Precise { INSTANCE;
        public boolean test(ItemStack stack) { return !stack.isEmpty() && Boolean.FALSE.equals(rotten(stack)); }
        public ItemStack displayStack(ItemStack stack) { var food = stack.get(SurvivalFood.TYPE); if (food != null) stack.set(SurvivalFood.TYPE, food.withDate(-2, -1)); return stack; }
        public CustomIngredientSerializer<?> getSerializer() { return NOT_ROTTEN; }
    }
    private record HasTrait(Identifier trait) implements Precise
    {
        public boolean test(ItemStack stack) { return !stack.isEmpty() && Survival.hasTrait(stack, trait); }
        public ItemStack displayStack(ItemStack stack) {
            var food = stack.get(SurvivalFood.TYPE);
            if (food != null && !food.traits().contains(trait)) { var traits = new ArrayList<>(food.traits()); traits.add(trait); stack.set(SurvivalFood.TYPE, new SurvivalFood(food.creationDate(), food.sealedAt(), traits, food.food(), food.sealedModifier())); }
            return stack;
        }
        public CustomIngredientSerializer<?> getSerializer() { return HAS_TRAIT; }
    }
    private record LacksTrait(Identifier trait) implements Precise
    {
        public boolean test(ItemStack stack) { return !stack.isEmpty() && !Survival.hasTrait(stack, trait); }
        public CustomIngredientSerializer<?> getSerializer() { return LACKS_TRAIT; }
    }
    private record Heat(Optional<Float> min, Optional<Float> max) implements Precise
    {
        public boolean test(ItemStack stack) {
            if (stack.isEmpty()) return false;
            var heat = stack.get(HeatComponent.TYPE); float temp = 0;
            if (heat != null) { var clock = IngredientClock.now(); if (heat.lastTick() != -1 && clock == null) return false; temp = heat.lastTick() == -1 ? heat.lastTemperature() : heat.temperature(stack, clock.ticks()); }
            return (min.isEmpty() || temp >= min.get()) && (max.isEmpty() || temp <= max.get());
        }
        public ItemStack displayStack(ItemStack stack) { stack.set(HeatComponent.TYPE, new HeatComponent(0, min.orElseGet(() -> max.orElse(0f)), -1)); return stack; }
        public CustomIngredientSerializer<?> getSerializer() { return HEAT; }
    }
    private record FluidContent(String fluid, int amount) implements Precise
    {
        public boolean test(ItemStack stack) {
            var spec = new com.google.gson.JsonObject(); spec.addProperty("fluid", fluid); spec.addProperty("amount", amount);
            var ingredient = new com.google.gson.JsonObject(); ingredient.addProperty("type", "tfc:fluid_content"); ingredient.add("fluid", spec);
            return RecipeIngredient.matches(ingredient, stack, null);
        }
        @Override public Stream<Holder<Item>> items() { return examples().map(stack -> stack.getItem().builtInRegistryHolder()); }
        @Override public Stream<ItemStack> examples()
        {
            var id = Identifier.tryParse(fluid.startsWith("#") ? fluid.substring(1) : fluid);
            if (id == null) return Stream.empty();
            var fluids = new ArrayList<net.minecraft.world.level.material.Fluid>();
            if (fluid.startsWith("#")) BuiltInRegistries.FLUID.get(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID, id))
                .ifPresent(set -> set.forEach(h -> { var f = h.value(); if (f.isSource(f.defaultFluidState())) fluids.add(f); }));
            else BuiltInRegistries.FLUID.getOptional(id).ifPresent(fluids::add);
            var tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, LFC.id("fluid_item_ingredient_empty_containers"));
            var containers = BuiltInRegistries.ITEM.get(tag).map(set -> set.stream().map(Holder::value).toList()).orElse(List.of());
            return fluids.stream().flatMap(f -> containers.stream().map(item -> fill(item.getDefaultInstance(), f, amount))).filter(s -> !s.isEmpty());
        }
        public CustomIngredientSerializer<?> getSerializer() { return FLUID; }
    }
    private static ItemStack fill(ItemStack item, net.minecraft.world.level.material.Fluid fluid, int amount)
    {
        final ItemStack[] stack = {item.copyWithCount(1)};
        var slot = new net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage() {
            @Override protected ItemStack getStack() { return stack[0]; }
            @Override protected void setStack(ItemStack value) { stack[0] = value; }
        };
        var storage = net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext.ofSingleSlot(slot)
            .find(net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.ITEM);
        if (storage == null) return ItemStack.EMPTY;
        long required = (long) amount * net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.BUCKET / 1000;
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            if (storage.insert(net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(fluid), Long.MAX_VALUE, tx) < required) return ItemStack.EMPTY;
            tx.commit();
        }
        return stack[0];
    }
    private CustomRecipeIngredients() {}
}

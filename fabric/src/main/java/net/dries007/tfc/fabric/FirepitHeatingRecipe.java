/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.List;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

final class FirepitHeatingRecipe
    implements Recipe<FirepitHeatingRecipe.Input>
{
    private final List<String> ingredients;
    private final Output output;
    private final float temperature;
    private final boolean notRotten;
    private final boolean useDurability;
    private final Match[] predicates;

    FirepitHeatingRecipe(List<String> ingredients, Output output, float temperature, boolean notRotten, boolean useDurability)
    {
        this.ingredients = List.copyOf(ingredients);
        this.output = output;
        this.temperature = temperature;
        this.notRotten = notRotten;
        this.useDurability = useDurability;
        this.predicates = this.ingredients.stream().map(FirepitHeatingRecipe::prepare).toArray(Match[]::new);
    }

    List<String> ingredients() { return ingredients; }
    Output output() { return output; }
    float temperature() { return temperature; }
    boolean notRotten() { return notRotten; }
    boolean useDurability() { return useDurability; }

    @FunctionalInterface
    private interface Match
    {
        boolean test(ItemStack stack, ServerLevel level);
    }

    /** Compile IDs once per recipe reload. Hold tag keys, never resolved tag contents. */
    private static Match prepare(String expression)
    {
        final JsonElement value = expression.startsWith("@json:")
            ? JsonParser.parseString(expression.substring(6)) : new JsonPrimitive(expression);
        if (!RecipeIngredient.supports(value)) throw new IllegalArgumentException("Unsupported heating ingredient " + expression);
        if (value.isJsonPrimitive()) return prepareId(value.getAsString());
        if (value.isJsonObject())
        {
            final JsonObject obj = value.getAsJsonObject();
            if (obj.has("item")) return prepareId(obj.get("item").getAsString());
            if (obj.has("tag")) return prepareId("#" + obj.get("tag").getAsString());
        }
        // Conditional alternatives must retain each branch's own freshness and heat predicates.
        return (stack, level) -> RecipeIngredient.matchesValidated(value, stack, level);
    }

    private static Match prepareId(String name)
    {
        if (name.startsWith("#"))
        {
            final var tag = TagKey.create(Registries.ITEM, Identifier.parse(name.substring(1)));
            return (stack, level) -> stack.is(tag);
        }
        final var id = Identifier.parse(name);
        return (stack, level) -> id.equals(stack.getItem().builtInRegistryHolder().key().identifier());
    }

    record Output(String item, int count, String fluid, int amount, float chance, boolean copyFood)
    {
        static final Codec<Output> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("item", "").forGetter(Output::item),
            Codec.intRange(0, 99).optionalFieldOf("count", 1).forGetter(Output::count),
            Codec.STRING.optionalFieldOf("fluid", "").forGetter(Output::fluid),
            Codec.INT.optionalFieldOf("amount", 0).forGetter(Output::amount),
            Codec.FLOAT.optionalFieldOf("chance", 1f).forGetter(Output::chance),
            Codec.BOOL.optionalFieldOf("copy_food", false).forGetter(Output::copyFood)
        ).apply(i, Output::new));

        // TFC scales the output by the batch before applying its chance modifier.
        // Only small vessels heat an entire stack in one operation.
        ItemStack roll(ItemStack result, int batches, RandomSource random)
        {
            if (result.isEmpty()) return ItemStack.EMPTY;
            final int attempts = Math.multiplyExact(result.getCount(), batches);
            int produced = attempts;
            if (chance < 1)
            {
                produced = 0;
                for (int i = 0; i < attempts; i++)
                    if (random.nextDouble() < chance) produced++;
            }
            if (produced == 0) return ItemStack.EMPTY;
            result.setCount(produced);
            return result;
        }
    }

    static final RecipeType<FirepitHeatingRecipe> TYPE = new RecipeType<>() {};
    private static final MapCodec<FirepitHeatingRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Codec.STRING.listOf().fieldOf("ingredients").forGetter(FirepitHeatingRecipe::ingredients),
        Output.CODEC.fieldOf("output").forGetter(FirepitHeatingRecipe::output),
        Codec.FLOAT.fieldOf("temperature").forGetter(FirepitHeatingRecipe::temperature),
        Codec.BOOL.optionalFieldOf("not_rotten", false).forGetter(FirepitHeatingRecipe::notRotten),
        Codec.BOOL.optionalFieldOf("use_durability", false).forGetter(FirepitHeatingRecipe::useDurability)
    ).apply(i, FirepitHeatingRecipe::new));
    private static final Codec<FirepitHeatingRecipe> ORIGINAL = Codec.PASSTHROUGH.comapFlatMap(dynamic -> {
        try
        {
            return DataResult.success(readOriginal(dynamic.convert(JsonOps.INSTANCE).getValue().getAsJsonObject()));
        }
        catch (RuntimeException e)
        {
            return DataResult.error(() -> "Invalid TFC heating recipe: " + e.getMessage());
        }
    }, recipe -> new Dynamic<>(JsonOps.INSTANCE, new JsonObject()));
    private static final MapCodec<FirepitHeatingRecipe> DATA_CODEC = MapCodec.assumeMapUnsafe(
        Codec.either(CODEC.codec(), ORIGINAL).xmap(either -> either.map(a -> a, b -> b), Either::left));
    static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, FirepitHeatingRecipe> STREAM = ByteBufCodecs.fromCodecWithRegistriesTrusted(CODEC.codec());
    private static final RecipeSerializer<FirepitHeatingRecipe> SERIALIZER = new RecipeSerializer<>(DATA_CODEC, STREAM);

    private static FirepitHeatingRecipe readOriginal(JsonObject json)
    {
        final JsonElement originalIngredient = json.get("ingredient");
        if (!RecipeIngredient.supports(originalIngredient)) throw new IllegalArgumentException("unsupported ingredient " + originalIngredient);
        // Preserve the complete boolean expression; flattening alternatives loses
        // per-branch freshness, tags and custom predicates in datapack recipes.
        final List<String> ingredients = List.of("@json:" + originalIngredient);
        final boolean notRotten = false;
        JsonObject item = json.has("result_item") ? json.getAsJsonObject("result_item") : new JsonObject();
        final JsonArray modifiers = item.has("modifiers") ? item.getAsJsonArray("modifiers") : new JsonArray();
        float chance = 1;
        boolean copyFood = false;
        for (JsonElement value : modifiers)
        {
            final JsonObject modifier = value.getAsJsonObject();
            final String type = modifier.get("type").getAsString();
            if (type.equals("tfc:copy_food")) copyFood = true;
            else if (type.equals("tfc:chance")) chance = modifier.get("chance").getAsFloat();
            else throw new IllegalArgumentException("unsupported result modifier " + type);
        }
        if (item.has("stack")) item = item.getAsJsonObject("stack");
        final JsonObject fluid = json.has("result_fluid") ? json.getAsJsonObject("result_fluid") : new JsonObject();
        final int count = integer(item, "count", 1);
        if (count < 0 || count > 99) throw new IllegalArgumentException("Heating output exceeds item stack bounds");
        final Output output = new Output(string(item, "id", ""), count,
            string(fluid, "id", ""), integer(fluid, "amount", 0), chance, copyFood);
        return new FirepitHeatingRecipe(ingredients, output, json.get("temperature").getAsFloat(), notRotten,
            json.has("use_durability") && json.get("use_durability").getAsBoolean());
    }

    private static String string(JsonObject object, String name, String fallback)
    {
        return object.has(name) ? object.get(name).getAsString() : fallback;
    }

    private static int integer(JsonObject object, String name, int fallback)
    {
        return object.has(name) ? object.get(name).getAsInt() : fallback;
    }

    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_TYPE, LFC.id("heating"), TYPE);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("heating"), SERIALIZER);
    }

    record Input(ItemStack stack) implements RecipeInput
    {
        @Override public ItemStack getItem(int slot) { if (slot != 0) throw new IndexOutOfBoundsException(slot); return stack; }
        @Override public int size() { return 1; }
    }

    @Override public boolean matches(Input input, Level level)
    {
        final ItemStack stack = input.stack();
        if (stack.isEmpty() || notRotten && level instanceof ServerLevel server && Survival.isRotten(server, stack)) return false;
        final ServerLevel serverLevel = level instanceof ServerLevel server ? server : null;
        for (Match predicate : predicates)
            if (predicate.test(stack, serverLevel)) return true;
        return false;
    }

    @Override public ItemStack assemble(Input input)
    {
        final Identifier id = Identifier.tryParse(output.item());
        return id == null ? ItemStack.EMPTY : BuiltInRegistries.ITEM.getOptional(id)
            .map(item -> new ItemStack(item, output.count())).orElse(ItemStack.EMPTY);
    }
    @Override public RecipeSerializer<FirepitHeatingRecipe> getSerializer() { return SERIALIZER; }
    @Override public RecipeType<FirepitHeatingRecipe> getType() { return TYPE; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}

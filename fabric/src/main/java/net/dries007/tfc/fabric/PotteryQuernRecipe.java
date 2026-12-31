/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.List;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

record PotteryQuernRecipe(JsonElement ingredient, Product result) implements Recipe<PotteryQuernRecipe.Input>
{
    private static final Codec<JsonElement> INGREDIENT = Codec.PASSTHROUGH.xmap(
        value -> value.convert(JsonOps.INSTANCE).getValue(), value -> new Dynamic<>(JsonOps.INSTANCE, value));
    private static final StreamCodec<io.netty.buffer.ByteBuf, JsonElement> INGREDIENT_STREAM =
        ByteBufCodecs.STRING_UTF8.map(JsonParser::parseString, JsonElement::toString);

    record Modifier(String type)
    {
        static final Codec<Modifier> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("type").forGetter(Modifier::type)).apply(i, Modifier::new));
    }
    record Provider(ItemStackTemplate stack, List<Modifier> modifiers)
    {
        static final Codec<Provider> CODEC = RecordCodecBuilder.create(i -> i.group(
            ItemStackTemplate.CODEC.fieldOf("stack").forGetter(Provider::stack),
            Modifier.CODEC.listOf().fieldOf("modifiers").forGetter(Provider::modifiers)).apply(i, Provider::new));
    }
    record Product(ItemStackTemplate stack, boolean copyFood)
    {
        static final Codec<Product> CODEC = Codec.either(ItemStackTemplate.CODEC, Provider.CODEC).flatXmap(value -> {
            if (value.left().isPresent()) return DataResult.success(new Product(value.left().get(), false));
            final Provider provider = value.right().orElseThrow();
            if (provider.modifiers().stream().anyMatch(modifier -> !modifier.type().equals("tfc:copy_food")))
                return DataResult.error(() -> "Unsupported quern result modifier");
            return DataResult.success(new Product(provider.stack(), !provider.modifiers().isEmpty()));
        }, value -> DataResult.success(value.copyFood()
            ? Either.right(new Provider(value.stack(), List.of(new Modifier("tfc:copy_food"))))
            : Either.left(value.stack())));
        static final StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Product> STREAM = StreamCodec.composite(
            ItemStackTemplate.STREAM_CODEC, Product::stack, ByteBufCodecs.BOOL, Product::copyFood, Product::new);
    }

    static final RecipeType<PotteryQuernRecipe> TYPE = new RecipeType<>() {};
    private static final MapCodec<PotteryQuernRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        INGREDIENT.fieldOf("ingredient").forGetter(PotteryQuernRecipe::ingredient),
        Product.CODEC.fieldOf("result").forGetter(PotteryQuernRecipe::result)
    ).apply(i, PotteryQuernRecipe::new));
    private static final RecipeSerializer<PotteryQuernRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, StreamCodec.composite(
        INGREDIENT_STREAM, PotteryQuernRecipe::ingredient, Product.STREAM, PotteryQuernRecipe::result, PotteryQuernRecipe::new));

    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_TYPE, LFC.id("quern"), TYPE);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("quern"), SERIALIZER);
    }

    record Input(ItemStack stack) implements RecipeInput
    {
        @Override public ItemStack getItem(int slot)
        {
            if (slot != 0) throw new IndexOutOfBoundsException(slot);
            return stack;
        }
        @Override public int size() { return 1; }
    }

    static boolean matches(JsonElement expression, ItemStack stack, Level level)
    {
        if (expression.isJsonArray())
        {
            for (JsonElement child : expression.getAsJsonArray()) if (matches(child, stack, level)) return true;
            return false;
        }
        if (expression.isJsonPrimitive()) return matchesId(expression.getAsString(), stack);
        if (!expression.isJsonObject()) return false;
        JsonObject object = expression.getAsJsonObject();
        if (object.has("item")) return matchesId(object.get("item").getAsString(), stack);
        if (object.has("tag")) return matchesId("#" + object.get("tag").getAsString(), stack);
        if (!object.has("type")) return false;
        return switch (object.get("type").getAsString())
        {
            case "tfc:not_rotten" -> !(level instanceof ServerLevel server) || !Survival.isRotten(server, stack);
            case "tfc:and" -> {
                if (!object.has("children") || !object.get("children").isJsonArray()) yield false;
                boolean all = true;
                for (JsonElement child : object.getAsJsonArray("children")) all &= matches(child, stack, level);
                yield all;
            }
            case "tfc:or" -> object.has("children") && matches(object.get("children"), stack, level);
            default -> false;
        };
    }

    private static boolean matchesId(String id, ItemStack stack)
    {
        Identifier parsed = Identifier.tryParse(id.startsWith("#") ? id.substring(1) : id);
        if (parsed == null) return false;
        return id.startsWith("#") ? stack.is(TagKey.create(Registries.ITEM, parsed))
            : BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(parsed);
    }

    @Override public boolean matches(Input input, Level level) { return matches(ingredient, input.stack(), level); }
    @Override public ItemStack assemble(Input input) { return result.stack().create(); }
    ItemStack assemble(ServerLevel level, Input input)
    {
        ItemStack output = assemble(input);
        return result.copyFood() ? Survival.copyAge(level, input.stack(), output) : output;
    }
    @Override public RecipeSerializer<PotteryQuernRecipe> getSerializer() { return SERIALIZER; }
    @Override public RecipeType<PotteryQuernRecipe> getType() { return TYPE; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/** Live loom recipe using upstream sized ingredients and output providers. */
record LoomMachineRecipe(JsonElement ingredient, RecipeOutput result, int steps, Identifier texture) implements Recipe<LoomMachineRecipe.Input>
{
    static final RecipeType<LoomMachineRecipe> TYPE = new RecipeType<>() {};
    private static final MapCodec<LoomMachineRecipe> CODEC = RecordCodecBuilder.<LoomMachineRecipe>mapCodec(i -> i.group(
        ExtraCodecs.JSON.fieldOf("ingredient").forGetter(LoomMachineRecipe::ingredient),
        RecipeOutput.CODEC.fieldOf("result").forGetter(LoomMachineRecipe::result),
        Codec.intRange(1, 10000).fieldOf("steps").forGetter(LoomMachineRecipe::steps),
        Identifier.CODEC.fieldOf("texture").forGetter(LoomMachineRecipe::texture)
    ).apply(i, LoomMachineRecipe::new)).validate(recipe -> RecipeIngredient.supports(recipe.ingredient)
        && recipe.count() >= 1 && recipe.count() <= 64
        ? DataResult.success(recipe) : DataResult.error(() -> "Invalid loom ingredient or count"));
    static final RecipeSerializer<LoomMachineRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, ByteBufCodecs.fromCodecWithRegistriesTrusted(CODEC.codec()));

    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_TYPE, LFC.id("loom"), TYPE);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("loom"), SERIALIZER);
    }
    int count()
    {
        if (!ingredient.isJsonObject() || !ingredient.getAsJsonObject().has("count")) return 1;
        try
        {
            JsonElement value = ingredient.getAsJsonObject().get("count");
            return value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() ? value.getAsBigDecimal().intValueExact() : -1;
        }
        catch (RuntimeException exception) { return -1; }
    }
    LoomRecipes.Recipe withId(Identifier id) { return new LoomRecipes.Recipe(id, ingredient.deepCopy(), count(), result, steps, texture); }
    record Input(ItemStack stack, ServerLevel level) implements RecipeInput
    {
        @Override public ItemStack getItem(int slot) { if (slot != 0) throw new IndexOutOfBoundsException(slot); return stack; }
        @Override public int size() { return 1; }
    }
    @Override public boolean matches(Input input, Level level) { return RecipeIngredient.matches(ingredient, input.stack(), level instanceof ServerLevel server ? server : input.level()); }
    @Override public ItemStack assemble(Input input) { return result.apply(input.stack(), input.level()); }
    @Override public RecipeSerializer<LoomMachineRecipe> getSerializer() { return SERIALIZER; }
    @Override public RecipeType<LoomMachineRecipe> getType() { return TYPE; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}

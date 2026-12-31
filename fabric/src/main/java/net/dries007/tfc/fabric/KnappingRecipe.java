/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.Optional;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

import net.dries007.tfc.util.data.KnappingPattern;

public record KnappingRecipe(Identifier material, KnappingPattern pattern, Optional<Ingredient> ingredient, ItemStackTemplate result)
    implements Recipe<KnappingRecipe.Input>
{
    static final RecipeType<KnappingRecipe> TYPE = new RecipeType<>() {};
    private static final MapCodec<KnappingRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Identifier.CODEC.fieldOf("knapping_type").forGetter(KnappingRecipe::material),
        KnappingPattern.CODEC.forGetter(KnappingRecipe::pattern),
        Ingredient.CODEC.optionalFieldOf("ingredient").forGetter(KnappingRecipe::ingredient),
        ItemStackTemplate.CODEC.fieldOf("result").forGetter(KnappingRecipe::result)
    ).apply(i, KnappingRecipe::new));

    private static final RecipeSerializer<KnappingRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, StreamCodec.composite(
        Identifier.STREAM_CODEC, KnappingRecipe::material,
        KnappingPattern.STREAM_CODEC, KnappingRecipe::pattern,
        Ingredient.OPTIONAL_CONTENTS_STREAM_CODEC, KnappingRecipe::ingredient,
        ItemStackTemplate.STREAM_CODEC, KnappingRecipe::result,
        KnappingRecipe::new
    ));

    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_TYPE, LFC.id("knapping"), TYPE);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("knapping"), SERIALIZER);
    }

    public record Input(Identifier material, KnappingPattern pattern, ItemStack source) implements RecipeInput
    {
        @Override
        public ItemStack getItem(int slot)
        {
            if (slot != 0) throw new IndexOutOfBoundsException(slot);
            return source;
        }

        @Override
        public int size()
        {
            return 1;
        }
    }

    @Override
    public boolean matches(Input input, Level level)
    {
        return material.equals(input.material) && input.pattern.matches(pattern)
            && (ingredient.isEmpty() || ingredient.get().test(input.source));
    }

    @Override
    public ItemStack assemble(Input input)
    {
        return result.create();
    }

    @Override
    public RecipeSerializer<KnappingRecipe> getSerializer()
    {
        return SERIALIZER;
    }

    @Override
    public RecipeType<KnappingRecipe> getType()
    {
        return TYPE;
    }

    @Override
    public boolean isSpecial()
    {
        return true;
    }

    @Override
    public boolean showNotification()
    {
        return false;
    }

    @Override
    public String group()
    {
        return "";
    }

    @Override
    public PlacementInfo placementInfo()
    {
        return PlacementInfo.NOT_PLACEABLE;
    }

    @Override
    public RecipeBookCategory recipeBookCategory()
    {
        return RecipeBookCategories.CRAFTING_MISC;
    }
}

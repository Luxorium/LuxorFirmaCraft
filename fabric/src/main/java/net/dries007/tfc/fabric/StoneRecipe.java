/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.Optional;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.dries007.tfc.fabric.common.recipes.ingredients.BlockIngredient;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** In-world block transformations used by chiseling, collapses and landslides. */
record StoneRecipe(Kind kind, BlockIngredient ingredient, Optional<BlockState> result,
                   Optional<Identifier> mode, Optional<RecipeOutput> itemOutput) implements Recipe<StoneRecipe.Input>
{
    private static final Codec<BlockState> STATE_CODEC = Codec.either(
        BuiltInRegistries.BLOCK.byNameCodec().xmap(Block::defaultBlockState, BlockState::getBlock), BlockState.CODEC
    ).xmap(e -> e.map(s -> s, s -> s), s -> s == s.getBlock().defaultBlockState() ? Either.left(s) : Either.right(s));

    enum Kind
    {
        CHISEL("chisel"), COLLAPSE("collapse"), LANDSLIDE("landslide");
        final String id;
        final RecipeType<StoneRecipe> type = new RecipeType<>() {};
        final RecipeSerializer<StoneRecipe> serializer;
        Kind(String id)
        {
            this.id = id;
            final MapCodec<StoneRecipe> codec = RecordCodecBuilder.mapCodec(i -> i.group(
                BlockIngredient.CODEC.fieldOf("ingredient").forGetter(StoneRecipe::ingredient),
                STATE_CODEC.optionalFieldOf("result").forGetter(StoneRecipe::result),
                Identifier.CODEC.optionalFieldOf("mode").forGetter(StoneRecipe::mode),
                RecipeOutput.CODEC.optionalFieldOf("item_output").forGetter(StoneRecipe::itemOutput)
            ).apply(i, (ingredient, result, mode, itemOutput) -> new StoneRecipe(this, ingredient, result, mode, itemOutput)));
            serializer = new RecipeSerializer<>(codec, ByteBufCodecs.fromCodecWithRegistriesTrusted(codec.codec()));
        }
    }

    static void register()
    {
        for (Kind kind : Kind.values())
        {
            Registry.register(BuiltInRegistries.RECIPE_TYPE, LFC.id(kind.id), kind.type);
            Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id(kind.id), kind.serializer);
        }
    }

    static StoneRecipe find(ServerLevel level, Kind kind, BlockState state, Identifier mode)
    {
        return level.getServer().getRecipeManager().getRecipeFor(kind.type, new Input(state, mode), level)
            .map(RecipeHolder::value).orElse(null);
    }

    record Input(BlockState state, Identifier mode) implements RecipeInput
    {
        @Override public ItemStack getItem(int slot) { throw new IndexOutOfBoundsException(slot); }
        @Override public int size() { return 0; }
        @Override public boolean isEmpty() { return false; }
    }

    @Override public boolean matches(Input input, Level level)
    {
        return ingredient.test(input.state()) && (kind != Kind.CHISEL || mode.isPresent() && mode.get().equals(input.mode()));
    }
    @Override public ItemStack assemble(Input input) { return ItemStack.EMPTY; }
    @Override public RecipeSerializer<StoneRecipe> getSerializer() { return kind.serializer; }
    @Override public RecipeType<StoneRecipe> getType() { return kind.type; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}

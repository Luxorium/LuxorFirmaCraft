/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.List;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

record AlloyRecipe(List<Range> contents, Identifier result) implements Recipe<AlloyRecipe.Input>
{
    record Range(Identifier fluid, double min, double max)
    {
        static final Codec<Range> CODEC = RecordCodecBuilder.create(i -> i.group(
            Identifier.CODEC.fieldOf("fluid").forGetter(Range::fluid),
            Codec.DOUBLE.fieldOf("min").forGetter(Range::min),
            Codec.DOUBLE.fieldOf("max").forGetter(Range::max)).apply(i, Range::new));
        static final StreamCodec<RegistryFriendlyByteBuf, Range> STREAM = StreamCodec.composite(
            Identifier.STREAM_CODEC, Range::fluid, ByteBufCodecs.DOUBLE, Range::min, ByteBufCodecs.DOUBLE, Range::max, Range::new);
    }

    static final RecipeType<AlloyRecipe> TYPE = new RecipeType<>() {};
    private static final MapCodec<AlloyRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Range.CODEC.listOf().fieldOf("contents").forGetter(AlloyRecipe::contents),
        Identifier.CODEC.fieldOf("result").forGetter(AlloyRecipe::result)).apply(i, AlloyRecipe::new));
    static final StreamCodec<RegistryFriendlyByteBuf, AlloyRecipe> STREAM = StreamCodec.composite(
        Range.STREAM.apply(ByteBufCodecs.list()), AlloyRecipe::contents,
        Identifier.STREAM_CODEC, AlloyRecipe::result, AlloyRecipe::new);
    private static final RecipeSerializer<AlloyRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, STREAM);

    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_TYPE, LFC.id("alloy"), TYPE);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("alloy"), SERIALIZER);
    }

    record Input(MetalAlloy alloy) implements RecipeInput
    {
        @Override public ItemStack getItem(int slot) { throw new IndexOutOfBoundsException(slot); }
        @Override public int size() { return 0; }
        @Override public boolean isEmpty() { return false; }
    }
    @Override public boolean matches(Input input, Level level) { return input.alloy().matches(this); }
    @Override public ItemStack assemble(Input input) { return ItemStack.EMPTY; }
    @Override public RecipeSerializer<AlloyRecipe> getSerializer() { return SERIALIZER; }
    @Override public RecipeType<AlloyRecipe> getType() { return TYPE; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}

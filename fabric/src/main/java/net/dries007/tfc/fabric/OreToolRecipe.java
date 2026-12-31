/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.function.BiConsumer;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;

/** Retain vanilla shaped recipe placement while transferring the head's forging quality to the tool. */
final class OreToolRecipe extends ShapedRecipe
{
    private static final MapCodec<OreToolRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        CommonInfo.MAP_CODEC.forGetter(recipe -> recipe.commonInfo),
        CraftingBookInfo.MAP_CODEC.forGetter(recipe -> recipe.bookInfo),
        ShapedRecipePattern.MAP_CODEC.forGetter(recipe -> recipe.shape),
        ItemStackTemplate.CODEC.fieldOf("result").forGetter(recipe -> recipe.tool)
    ).apply(i, OreToolRecipe::new));

    private static final StreamCodec<RegistryFriendlyByteBuf, OreToolRecipe> NETWORK = StreamCodec.composite(
        CommonInfo.STREAM_CODEC, recipe -> recipe.commonInfo,
        CraftingBookInfo.STREAM_CODEC, recipe -> recipe.bookInfo,
        ShapedRecipePattern.STREAM_CODEC, recipe -> recipe.shape,
        ItemStackTemplate.STREAM_CODEC, recipe -> recipe.tool,
        OreToolRecipe::new
    );

    // ShapedRecipe#getSerializer fixes the generic type to ShapedRecipe.
    private static final RecipeSerializer<ShapedRecipe> ASSEMBLY = new RecipeSerializer<>(
        CODEC.xmap(recipe -> recipe, OreToolRecipe.class::cast),
        NETWORK.map(recipe -> recipe, OreToolRecipe.class::cast)
    );

    private static BiConsumer<ItemStack, ItemStack> copyQuality = (head, tool) -> {};

    static void onAssembly(BiConsumer<ItemStack, ItemStack> action)
    {
        copyQuality = action;
    }

    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("tool_assembly"), ASSEMBLY);
    }

    private final ShapedRecipePattern shape;
    private final ItemStackTemplate tool;

    private OreToolRecipe(CommonInfo info, CraftingBookInfo book, ShapedRecipePattern shape, ItemStackTemplate tool)
    {
        super(info, book, shape, tool);
        this.shape = shape;
        this.tool = tool;
    }

    @Override
    public RecipeSerializer<ShapedRecipe> getSerializer()
    {
        return ASSEMBLY;
    }

    @Override
    public ItemStack assemble(CraftingInput input)
    {
        final ItemStack tool = super.assemble(input);
        // All these recipes put the head above the handle. CraftingInput trims unused rows and columns.
        copyQuality.accept(input.getItem(0), tool);
        return tool;
    }
}

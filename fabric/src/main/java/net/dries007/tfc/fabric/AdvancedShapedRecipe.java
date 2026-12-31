/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Optional;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;

/** Advanced shaped recipes whose providers use supported item-stack modifiers. */
final class AdvancedShapedRecipe extends ShapedRecipe
{
    private static final Codec<RecipeOutput> RESULT = RecipeOutput.CODEC.validate(provider -> provider.stack().isPresent()
        ? DataResult.success(provider) : DataResult.error(() -> "Advanced shaped recipe needs an output stack"));

    private static final MapCodec<AdvancedShapedRecipe> CODEC = RecordCodecBuilder.<AdvancedShapedRecipe>mapCodec(i -> i.group(
        CommonInfo.MAP_CODEC.forGetter(recipe -> recipe.commonInfo),
        CraftingBookInfo.MAP_CODEC.forGetter(recipe -> recipe.bookInfo),
        ShapedRecipePattern.MAP_CODEC.forGetter(recipe -> recipe.shape),
        RESULT.fieldOf("result").forGetter(recipe -> recipe.result),
        RecipeOutput.CODEC.optionalFieldOf("remainder").forGetter(recipe -> recipe.remainder),
        Codec.intRange(0, 2).optionalFieldOf("input_row", 0).forGetter(recipe -> recipe.inputRow),
        Codec.intRange(0, 2).optionalFieldOf("input_column", 0).forGetter(recipe -> recipe.inputColumn),
        RecipeCondition.CODEC.listOf().optionalFieldOf("tfc_conditions", List.of()).forGetter(recipe -> recipe.conditions)
    ).apply(i, AdvancedShapedRecipe::new)).validate(recipe -> recipe.conditions.stream().allMatch(c -> c.index() < recipe.shape.ingredients().size() && recipe.shape.ingredients().get(c.index()).isPresent())
        ? DataResult.success(recipe) : DataResult.error(() -> "Invalid shaped ingredient condition index"));
    private static final StreamCodec<RegistryFriendlyByteBuf, AdvancedShapedRecipe> STREAM = StreamCodec.composite(
        CommonInfo.STREAM_CODEC, recipe -> recipe.commonInfo,
        CraftingBookInfo.STREAM_CODEC, recipe -> recipe.bookInfo,
        ShapedRecipePattern.STREAM_CODEC, recipe -> recipe.shape,
        RecipeOutput.STREAM, recipe -> recipe.result,
        ByteBufCodecs.optional(RecipeOutput.STREAM), recipe -> recipe.remainder,
        ByteBufCodecs.VAR_INT, recipe -> recipe.inputRow,
        ByteBufCodecs.VAR_INT, recipe -> recipe.inputColumn,
        RecipeCondition.STREAM.apply(ByteBufCodecs.list(9)), recipe -> recipe.conditions,
        AdvancedShapedRecipe::new);
    private static final RecipeSerializer<ShapedRecipe> SERIALIZER = new RecipeSerializer<>(
        CODEC.xmap(recipe -> recipe, AdvancedShapedRecipe.class::cast),
        STREAM.map(recipe -> recipe, AdvancedShapedRecipe.class::cast));

    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, Identifier.fromNamespaceAndPath("tfc", "advanced_shaped_crafting"), SERIALIZER);
    }

    private final ShapedRecipePattern shape;
    private final RecipeOutput result;
    private final Optional<RecipeOutput> remainder;
    private final int inputRow, inputColumn;
    private final List<RecipeCondition> conditions;

    private AdvancedShapedRecipe(CommonInfo info, CraftingBookInfo book, ShapedRecipePattern shape,
        RecipeOutput result, Optional<RecipeOutput> remainder, int inputRow, int inputColumn, List<RecipeCondition> conditions)
    {
        super(info, book, shape, result.stack().orElseThrow(() -> new IllegalArgumentException("Advanced shaped recipe needs an output stack")));
        this.shape = shape;
        this.result = result;
        this.remainder = remainder;
        this.inputRow = inputRow;
        this.inputColumn = inputColumn;
        this.conditions = List.copyOf(conditions);
    }

    @Override
    public RecipeSerializer<ShapedRecipe> getSerializer()
    {
        return SERIALIZER;
    }

    @Override
    public boolean isSpecial() { return result.dependsOnInput(); }

    @Override
    public ItemStack assemble(CraftingInput input)
    {
        int slot = translateMatch(input, RecipeContext.level());
        return result.applySingle(slot < 0 ? ItemStack.EMPTY : input.getItem(slot), RecipeContext.level(), input.items());
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input)
    {
        if (remainder.isEmpty()) return RecipeRemainders.defaults(input);
        final NonNullList<ItemStack> remaining = RecipeRemainders.defaults(input);
        int slot = translateMatch(input, RecipeContext.level());
        ItemStack primary = slot < 0 ? ItemStack.EMPTY : input.getItem(slot);
        for (int i = 0; i < input.size(); i++)
        {
            ItemStack stack = input.getItem(i);
            if (ItemStack.isSameItem(primary, stack)) remaining.set(i, remainder.get().applySingle(stack, RecipeContext.level(), input.items()));
        }
        return remaining;
    }

    @Override
    public boolean matches(CraftingInput input, Level level)
    {
        if (conditions.isEmpty() || level != null && level.isClientSide()) return super.matches(input, level);
        ServerLevel server = level instanceof ServerLevel value ? value : null;
        for (int col = 0; col <= input.width() - shape.width(); col++)
            for (int row = 0; row <= input.height() - shape.height(); row++)
                if (matchesAt(input, col, row, true, server) || matchesAt(input, col, row, false, server)) return true;
        return false;
    }

    private int translateMatch(CraftingInput input, ServerLevel level)
    {
        int width = shape.width(), height = shape.height();
        if (inputColumn >= width || inputRow >= height) return -1;
        for (int col = 0; col <= input.width() - width; col++)
        {
            for (int row = 0; row <= input.height() - height; row++)
            {
                if (matchesAt(input, col, row, true, level)) return col + width - inputColumn - 1 + (row + inputRow) * input.width();
                if (matchesAt(input, col, row, false, level)) return col + inputColumn + (row + inputRow) * input.width();
            }
        }
        return -1;
    }

    private boolean matchesAt(CraftingInput input, int startCol, int startRow, boolean mirrored, ServerLevel level)
    {
        int width = shape.width(), height = shape.height();
        for (int row = 0; row < input.height(); row++)
        {
            for (int col = 0; col < input.width(); col++)
            {
                int x = col - startCol, y = row - startRow;
                Optional<Ingredient> expected = x >= 0 && x < width && y >= 0 && y < height
                    ? shape.ingredients().get((mirrored ? width - x - 1 : x) + y * width) : Optional.empty();
                ItemStack actual = input.getItem(col, row);
                if (!Ingredient.testOptionalIngredient(expected, actual)) return false;
                if (expected.isPresent())
                {
                    int index = (mirrored ? width - x - 1 : x) + y * width;
                    for (RecipeCondition condition : conditions)
                        if (condition.index() == index && !RecipeIngredient.matches(condition.ingredient(), actual, level)) return false;
                }
            }
        }
        return true;
    }

    static void copyForging(ItemStack input, ItemStack output)
    {
        ForgingBonus.copy(input, output);
    }
}

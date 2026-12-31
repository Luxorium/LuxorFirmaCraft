/* Licensed under the EUPL, Version 1.2. */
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
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.level.Level;

/** Advanced shapeless crafting with upstream primary-input and provider semantics. */
final class AdvancedShapelessRecipe implements CraftingRecipe
{
    private static final Codec<RecipeOutput> RESULT = RecipeOutput.CODEC.validate(provider -> provider.producesStack()
        ? DataResult.success(provider) : DataResult.error(() -> "Advanced shapeless recipe needs an output stack or input-copy modifier"));
    private static final MapCodec<AdvancedShapelessRecipe> CODEC = RecordCodecBuilder.<AdvancedShapelessRecipe>mapCodec(i -> i.group(
        Recipe.CommonInfo.MAP_CODEC.forGetter(recipe -> recipe.info),
        CraftingBookInfo.MAP_CODEC.forGetter(recipe -> recipe.book),
        Ingredient.CODEC.listOf(1, 9).fieldOf("ingredients").forGetter(recipe -> recipe.ingredients),
        RESULT.fieldOf("result").forGetter(recipe -> recipe.result),
        RecipeOutput.CODEC.optionalFieldOf("remainder").forGetter(recipe -> recipe.remainder),
        Ingredient.CODEC.optionalFieldOf("primary_ingredient").forGetter(recipe -> recipe.primary),
        RecipeCondition.CODEC.listOf().optionalFieldOf("tfc_conditions", List.of()).forGetter(recipe -> recipe.conditions),
        RecipeCondition.CODEC.optionalFieldOf("tfc_primary_condition").forGetter(recipe -> recipe.primaryCondition)
    ).apply(i, AdvancedShapelessRecipe::new)).validate(recipe -> recipe.conditions.stream().allMatch(c -> c.index() < recipe.ingredients.size())
        ? DataResult.success(recipe) : DataResult.error(() -> "Invalid shapeless ingredient condition index"));
    private static final StreamCodec<RegistryFriendlyByteBuf, AdvancedShapelessRecipe> STREAM = StreamCodec.composite(
        Recipe.CommonInfo.STREAM_CODEC, recipe -> recipe.info,
        CraftingBookInfo.STREAM_CODEC, recipe -> recipe.book,
        Ingredient.CONTENTS_STREAM_CODEC.apply(ByteBufCodecs.list(9)), recipe -> recipe.ingredients,
        RecipeOutput.STREAM, recipe -> recipe.result,
        ByteBufCodecs.optional(RecipeOutput.STREAM), recipe -> recipe.remainder,
        ByteBufCodecs.optional(Ingredient.CONTENTS_STREAM_CODEC), recipe -> recipe.primary,
        RecipeCondition.STREAM.apply(ByteBufCodecs.list(9)), recipe -> recipe.conditions,
        ByteBufCodecs.optional(RecipeCondition.STREAM), recipe -> recipe.primaryCondition,
        AdvancedShapelessRecipe::new);
    private static final RecipeSerializer<AdvancedShapelessRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, STREAM);

    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, Identifier.fromNamespaceAndPath("tfc", "advanced_shapeless_crafting"), SERIALIZER);
    }

    private final Recipe.CommonInfo info;
    private final CraftingBookInfo book;
    private final List<Ingredient> ingredients;
    private final RecipeOutput result;
    private final Optional<RecipeOutput> remainder;
    private final Optional<Ingredient> primary;
    private final List<RecipeCondition> conditions;
    private final Optional<RecipeCondition> primaryCondition;
    private final ShapelessRecipe delegate;

    private AdvancedShapelessRecipe(Recipe.CommonInfo info, CraftingBookInfo book, List<Ingredient> ingredients,
        RecipeOutput result, Optional<RecipeOutput> remainder, Optional<Ingredient> primary, List<RecipeCondition> conditions, Optional<RecipeCondition> primaryCondition)
    {
        this.info = info;
        this.book = book;
        this.ingredients = List.copyOf(ingredients);
        this.result = result;
        this.remainder = remainder;
        this.primary = primary;
        this.conditions = List.copyOf(conditions);
        this.primaryCondition = primaryCondition;
        this.delegate = new ShapelessRecipe(info, book, result.stack().orElseGet(() -> new net.minecraft.world.item.ItemStackTemplate(net.minecraft.world.item.Items.BARRIER)), this.ingredients);
    }

    private ItemStack primary(CraftingInput input)
    {
        if (primary.isEmpty()) return ItemStack.EMPTY;
        for (ItemStack stack : input.items())
            if (primary.get().test(stack) && (primaryCondition.isEmpty() || RecipeIngredient.matches(primaryCondition.get().ingredient(), stack, RecipeContext.level()))) return stack;
        return ItemStack.EMPTY;
    }
    @Override public ItemStack assemble(CraftingInput input)
    {
        return result.applySingle(primary(input), RecipeContext.level(), input.items());
    }
    @Override public NonNullList<ItemStack> getRemainingItems(CraftingInput input)
    {
        final NonNullList<ItemStack> remaining = RecipeRemainders.defaults(input);
        if (remainder.isEmpty()) return remaining;
        ItemStack selected = primary(input);
        for (int slot = 0; slot < input.size(); slot++)
        {
            ItemStack stack = input.getItem(slot);
            if (ItemStack.isSameItem(selected, stack))
                remaining.set(slot, remainder.get().applySingle(stack, RecipeContext.level(), input.items()));
        }
        return remaining;
    }
    @Override public boolean matches(CraftingInput input, Level level)
    {
        if (!delegate.matches(input, level)) return false;
        if (conditions.isEmpty() || level != null && level.isClientSide()) return true;
        List<ItemStack> stacks = input.items().stream().filter(stack -> !stack.isEmpty()).toList();
        return stacks.size() == ingredients.size() && matchIngredient(0, 0, stacks, level instanceof net.minecraft.server.level.ServerLevel server ? server : null);
    }
    private boolean matchIngredient(int index, int used, List<ItemStack> stacks, net.minecraft.server.level.ServerLevel level)
    {
        if (index == ingredients.size()) return true;
        for (int slot = 0; slot < stacks.size(); slot++)
        {
            if ((used & 1 << slot) != 0 || !ingredients.get(index).test(stacks.get(slot))) continue;
            boolean accepted = true;
            for (RecipeCondition condition : conditions)
                if (condition.index() == index && !RecipeIngredient.matches(condition.ingredient(), stacks.get(slot), level)) { accepted = false; break; }
            if (accepted && matchIngredient(index + 1, used | 1 << slot, stacks, level)) return true;
        }
        return false;
    }
    @Override public boolean isSpecial() { return result.dependsOnInput(); }
    @Override public RecipeSerializer<AdvancedShapelessRecipe> getSerializer() { return SERIALIZER; }
    @Override public CraftingBookCategory category() { return delegate.category(); }
    @Override public PlacementInfo placementInfo() { return delegate.placementInfo(); }
    @Override public List<RecipeDisplay> display() { return result.stack().isPresent() ? delegate.display() : List.of(); }
    @Override public boolean showNotification() { return delegate.showNotification(); }
    @Override public String group() { return delegate.group(); }
}

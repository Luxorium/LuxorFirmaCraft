/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/** Extract a solid casting from one mold, retaining or breaking it by recipe chance. */
final class CastingCraftingRecipe extends CustomRecipe
{
    static final CastingCraftingRecipe INSTANCE = new CastingCraftingRecipe();
    private static final RecipeSerializer<CastingCraftingRecipe> SERIALIZER = new RecipeSerializer<>(MapCodec.unit(INSTANCE), StreamCodec.unit(INSTANCE));
    static void register() { Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("casting_crafting"), SERIALIZER); }
    private record Mold(int slot, ItemStack stack, Casting.Charge charge, Casting.Recipe recipe) {}
    private static Mold find(CraftingInput input, Level level)
    {
        if (level == null || input.ingredientCount() != 1) return null;
        for (int i = 0; i < input.size(); i++)
        {
            ItemStack inputStack = input.getItem(i);
            if (inputStack.isEmpty()) continue;
            if (!(inputStack.getItem() instanceof MoldItem)) return null;
            // Migration may change a stack; matching and previews must stay pure.
            ItemStack stack = inputStack.copy();
            if (MoldItem.hasLegacyFluid(stack) && !MoldItem.migrate(stack, level)) return null;
            Casting.Charge charge = stack.get(Casting.METAL);
            if (charge == null || charge.molten(level, level.getGameTime(), false)) return null;
            Casting.Recipe recipe = Casting.recipe(level, stack, charge.metal(level));
            return recipe != null && recipe.amount() <= charge.amount() ? new Mold(i, stack, charge, recipe) : null;
        }
        return null;
    }
    @Override public boolean matches(CraftingInput input, Level level) { return find(input, level) != null; }
    @Override public ItemStack assemble(CraftingInput input)
    {
        ServerLevel level = RecipeContext.level();
        Mold mold = find(input, level);
        if (mold == null) return ItemStack.EMPTY;
        ItemStack result = mold.recipe.stack().copy();
        float temperature = mold.charge.temperature(level, level.getGameTime(), false);
        HeatComponent previous = result.get(HeatComponent.TYPE);
        if (previous == null || previous.temperature(result, CalendarSystem.playerTicks(level)) < temperature)
            HeatComponent.setTemperature(result, level, temperature);
        return result;
    }
    @Override public NonNullList<ItemStack> getRemainingItems(CraftingInput input)
    {
        NonNullList<ItemStack> remaining = NonNullList.withSize(input.size(), ItemStack.EMPTY);
        ServerLevel level = RecipeContext.level();
        ServerPlayer player = RecipeContext.player();
        Mold mold = find(input, level);
        if (mold == null || player == null || !RecipeContext.remainder() || player.getRandom().nextFloat() <= mold.recipe.chance()) return remaining;
        ItemStack empty = mold.stack.copyWithCount(1);
        Casting.storePotteryHeat(empty, level, mold.charge.temperature(level, level.getGameTime(), false));
        empty.remove(Casting.METAL);
        remaining.set(mold.slot, empty);
        return remaining;
    }
    @Override public RecipeSerializer<CastingCraftingRecipe> getSerializer() { return SERIALIZER; }
}

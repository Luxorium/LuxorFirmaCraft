/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/** Combines exactly one glass batch and one empty blowpipe, retaining the batch stack. */
final class GlassBatchRecipe extends CustomRecipe
{
    private static final GlassBatchRecipe INSTANCE = new GlassBatchRecipe();
    private static final RecipeSerializer<GlassBatchRecipe> SERIALIZER = new RecipeSerializer<>(MapCodec.unit(INSTANCE), StreamCodec.unit(INSTANCE));
    private static final TagKey<Item> BATCHES = TagKey.create(Registries.ITEM, LFC.id("glass_batches"));
    static void register() { Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("glass_batch_attach"), SERIALIZER); }
    @Override public boolean matches(CraftingInput input, Level level)
    {
        if (input.ingredientCount() != 2) return false;
        boolean batch = false, pipe = false;
        for (ItemStack stack : input.items())
        {
            if (stack.isEmpty()) continue;
            if (stack.is(BATCHES) && !batch) batch = true;
            else if ((stack.is(LFC.item("blowpipe")) || stack.is(LFC.item("ceramic_blowpipe"))) && !pipe) pipe = true;
            else return false;
        }
        return batch && pipe;
    }
    @Override public ItemStack assemble(CraftingInput input)
    {
        ItemStack batch = ItemStack.EMPTY, pipe = ItemStack.EMPTY;
        for (ItemStack stack : input.items())
        {
            if (stack.is(BATCHES)) batch = stack;
            else if (!stack.isEmpty()) pipe = stack;
        }
        if (batch.isEmpty() || pipe.isEmpty()) return ItemStack.EMPTY;
        return load(pipe, batch);
    }
    static boolean isBatch(ItemStack stack) { return stack.is(BATCHES); }
    static ItemStack load(ItemStack pipe, ItemStack batch)
    {
        ItemStack output = new ItemStack(LFC.item(pipe.is(LFC.item("blowpipe")) ? "blowpipe_with_glass" : "ceramic_blowpipe_with_glass"));
        output.set(GlassOperations.TYPE, new GlassOperations(List.of(), batch.copyWithCount(1)));
        return output;
    }
    @Override public RecipeSerializer<GlassBatchRecipe> getSerializer() { return SERIALIZER; }
}

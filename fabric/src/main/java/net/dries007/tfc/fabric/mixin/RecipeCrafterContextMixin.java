/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.dries007.tfc.fabric.RecipeContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(CrafterBlock.class)
abstract class RecipeCrafterContextMixin
{
    @Shadow private void dispenseItem(ServerLevel level, BlockPos pos, CrafterBlockEntity crafter, ItemStack stack,
        BlockState state, RecipeHolder<?> recipe) { throw new AssertionError(); }

    @WrapOperation(method = "dispenseFrom", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/crafting/CraftingRecipe;assemble(Lnet/minecraft/world/item/crafting/RecipeInput;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack tfc$crafterResult(CraftingRecipe recipe, RecipeInput input, Operation<ItemStack> original,
        BlockState state, ServerLevel level, BlockPos pos)
    {
        return RecipeContext.with(level, null, false, () -> original.call(recipe, input));
    }

    @WrapOperation(method = "dispenseFrom", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/crafting/CraftingRecipe;getRemainingItems(Lnet/minecraft/world/item/crafting/CraftingInput;)Lnet/minecraft/core/NonNullList;"))
    private NonNullList<ItemStack> tfc$crafterRemainder(CraftingRecipe recipe, CraftingInput input, Operation<NonNullList<ItemStack>> original,
        BlockState state, ServerLevel level, BlockPos pos)
    {
        if (!(level.getBlockEntity(pos) instanceof CrafterBlockEntity crafter)) return original.call(recipe, input);
        var holder = CrafterBlock.getPotentialResults(level, input);
        if (holder.isEmpty() || holder.get().value() != recipe) return original.call(recipe, input);
        return RecipeContext.with(level, null, true,
            extra -> dispenseItem(level, pos, crafter, extra, state, holder.get()), () -> original.call(recipe, input));
    }
}

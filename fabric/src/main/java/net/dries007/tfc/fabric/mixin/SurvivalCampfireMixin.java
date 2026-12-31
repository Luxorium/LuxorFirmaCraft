/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import java.util.Optional;
import net.dries007.tfc.fabric.Survival;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(CampfireBlockEntity.class)
public abstract class SurvivalCampfireMixin
{
    @Redirect(method = "cookTick", at = @At(value = "INVOKE", target = "Ljava/util/Optional;orElse(Ljava/lang/Object;)Ljava/lang/Object;"))
    private static Object tfc$preserveFoodAge(Optional<ItemStack> result, Object fallback, ServerLevel level,
        BlockPos pos, BlockState state, CampfireBlockEntity campfire,
        RecipeManager.CachedCheck<SingleRecipeInput, CampfireCookingRecipe> recipes)
    {
        return result.isPresent() ? Survival.copyAge(level, (ItemStack) fallback, result.get()) : fallback;
    }
}

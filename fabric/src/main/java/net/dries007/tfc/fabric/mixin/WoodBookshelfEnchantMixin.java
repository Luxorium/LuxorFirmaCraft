/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.inventory.EnchantmentMenu;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.EnchantingTableBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(EnchantmentMenu.class)
abstract class WoodBookshelfEnchantMixin
{
    private static final TagKey<Block> TFC_SHELVES = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("tfc", "wood_bookshelves"));

    /** Replace vanilla's one point per TFC shelf with upstream's half point per book. */
    @ModifyArg(method = "lambda$slotsChanged$0(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;getEnchantmentCost(Lnet/minecraft/util/RandomSource;IILnet/minecraft/world/item/ItemStack;)I"), index = 2)
    private int lfc$bookshelfPower(int vanilla, @Local(argsOnly = true) Level level, @Local(argsOnly = true) BlockPos pos)
    {
        int halfPoints = 0;
        for (BlockPos offset : EnchantingTableBlock.BOOKSHELF_OFFSETS)
        {
            var shelf = level.getBlockState(pos.offset(offset));
            if (!shelf.is(TFC_SHELVES) || !EnchantingTableBlock.isValidBookShelf(level, pos, offset)) continue;
            vanilla--;
            for (var property : ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES)
                if (shelf.hasProperty(property) && shelf.getValue(property)) halfPoints++;
        }
        return vanilla + halfPoints / 2;
    }
}

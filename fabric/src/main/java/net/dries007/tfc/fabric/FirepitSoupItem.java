/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Soup retains and returns the specific bowl used to serve it. */
final class FirepitSoupItem extends Item
{
    FirepitSoupItem(Properties properties) { super(properties); }
    @Override public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity)
    {
        ItemStack bowl = RecipeBowl.get(stack);
        ItemStack result = super.finishUsingItem(stack, level, entity);
        if (result.isEmpty()) return bowl;
        if (entity instanceof Player player && !player.isCreative() && !level.isClientSide())
            if (!player.getInventory().add(bowl)) player.drop(bowl, false, net.minecraft.util.Prediction.SERVER_ONLY);
        return result;
    }
}

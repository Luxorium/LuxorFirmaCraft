/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BundleItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.BundleContents;
import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;
import net.dries007.tfc.fabric.common.component.size.Size;
import net.dries007.tfc.fabric.common.component.size.Weight;

/** Native bundle serialization and interactions, with TFC's basket size and weight limits. */
final class BasketItem extends BundleItem
{
    BasketItem(Properties properties) { super(properties); }
    static void register() { LFC.item("basket",p -> new BasketItem(p.stacksTo(1).component(DataComponents.BUNDLE_CONTENTS,BundleContents.EMPTY))); }
    @Override public ItemUseAnimation getUseAnimation(ItemStack stack) { return ItemUseAnimation.NONE; }
    static boolean fits(ItemStack stack)
    {
        if(stack.isEmpty()) return true;
        var size=ItemSizeManager.get(stack);
        return size.getSize(stack).isSmallerThan(Size.LARGE) && size.getWeight(stack).isSmallerThan(Weight.MEDIUM);
    }
    @Override public boolean overrideOtherStackedOnMe(ItemStack stack,ItemStack other,Slot slot,ClickAction action,Player player,SlotAccess access)
    {
        if(!fits(other)) return false;
        return super.overrideOtherStackedOnMe(stack,other,slot,action,player,access);
    }
    @Override public boolean overrideStackedOnOther(ItemStack stack,Slot slot,ClickAction action,Player player)
    {
        if(action==ClickAction.PRIMARY && !slot.getItem().isEmpty() && !fits(slot.getItem())) return false;
        return super.overrideStackedOnOther(stack,slot,action,player);
    }
}

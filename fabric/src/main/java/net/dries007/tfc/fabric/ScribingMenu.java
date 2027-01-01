/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.ItemCombinerMenuSlotDefinition;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;

/** Rename items using one ink item or 250 mB of usable liquid ink. */
final class ScribingMenu extends ItemCombinerMenu
{
    private static final TagKey<Item> INK=TagKey.create(Registries.ITEM,LFC.id("scribing_ink"));
    private static final TagKey<Fluid> INK_FLUID=TagKey.create(Registries.FLUID,LFC.id("usable_in_scribing_table"));
    private String name="";
    ScribingMenu(int id,Inventory inventory,ContainerLevelAccess access) {
        super(Scribing.menu,id,inventory,access,ItemCombinerMenuSlotDefinition.create().withSlot(0,27,47,s->true).withSlot(1,76,47,s->true).withResultSlot(2,134,47).build());
    }
    private record Drained(ItemStack remainder) {}
    private static Drained drain(ItemStack input,boolean commit) {
        if(input.isEmpty()) return null;
        final class One extends SingleStackStorage {
            ItemStack stack=input.copyWithCount(1);
            @Override protected ItemStack getStack() { return stack; }
            @Override protected void setStack(ItemStack next) { stack=next; }
        }
        One slot=new One(); var storage=ContainerItemContext.ofSingleSlot(slot).find(FluidStorage.ITEM); if(storage==null) return null;
        try(Transaction tx=Transaction.openOuter()) {
            for(var view:storage.nonEmptyViews()) {
                var fluid=view.getResource(); if(!fluid.getFluid().builtInRegistryHolder().is(INK_FLUID)) continue;
                long amount=storage.extract(fluid,FluidConstants.BUCKET/4,tx);
                if(amount!=FluidConstants.BUCKET/4) {
                    if(amount!=0) return null;
                    amount=storage.extract(fluid,FluidConstants.BUCKET,tx);
                    if(amount!=FluidConstants.BUCKET) return null;
                }
                if(commit) tx.commit();
                return new Drained(slot.stack.copy());
            }
        }
        return null;
    }
    static boolean ink(ItemStack item) { return !item.isEmpty() && (item.is(INK) || drain(item,false)!=null); }
    @Override protected boolean mayPickup(Player player,boolean hasItem) { return hasItem && (player.getAbilities().instabuild || ink(inputSlots.getItem(1))); }
    @Override protected void onTake(Player player,ItemStack stack) {
        access.execute((level, pos) -> TFCSounds.SCRIBING_TABLE.play(level, pos));
        inputSlots.setItem(0,ItemStack.EMPTY);
        ItemStack input=inputSlots.getItem(1); if(input.isEmpty()) return;
        Drained drained=drain(input,true);
        if(drained!=null) {
            if(input.getCount()==1) inputSlots.setItem(1,drained.remainder());
            else { input.shrink(1); inputSlots.setItem(1,input); if(!drained.remainder().isEmpty()) player.getInventory().placeItemBackInInventory(drained.remainder(),net.minecraft.util.Prediction.SERVER_ONLY); }
        } else if(input.is(INK)) { input.shrink(1); inputSlots.setItem(1,input); }
    }
    @Override protected boolean isValidBlock(BlockState state) { return state.getBlock() instanceof Scribing; }
    @Override public void createResult() {
        ItemStack input=inputSlots.getItem(0); if(input.isEmpty()) { resultSlots.setItem(0,ItemStack.EMPTY); broadcastChanges(); return; }
        ItemStack output=input.copy();
        if(name.isBlank()) { if(input.has(DataComponents.CUSTOM_NAME)) output.remove(DataComponents.CUSTOM_NAME); else output=ItemStack.EMPTY; }
        else if(!name.equals(input.getHoverName().getString())) output.set(DataComponents.CUSTOM_NAME,Component.literal(name)); else output=ItemStack.EMPTY;
        resultSlots.setItem(0,output); broadcastChanges();
    }
    boolean canRename(net.minecraft.server.level.ServerPlayer player)
    {
        return player.canInteractWithLevel() && access.evaluate((level, pos) -> level == player.level()
            && level.hasChunkAt(pos) && player.isWithinBlockInteractionRange(pos, 4) && level.mayInteract(player, pos), false)
            && stillValid(player);
    }
    void setName(String name) { this.name=StringUtil.filterText(name.length()>50 ? name.substring(0,50) : name); createResult(); }
}

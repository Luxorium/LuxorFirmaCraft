/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.dries007.tfc.fabric.util.data.Fuel;

final class FireboxMenu extends AbstractContainerMenu
{
    private static final ExtendedMenuType<FireboxMenu,BlockPos> TYPE=new ExtendedMenuType<>(FireboxMenu::new,BlockPos.STREAM_CODEC);
    final SimpleContainerData meters; private final FireboxData box; private final BlockPos pos;
    static void register() { Registry.register(BuiltInRegistries.MENU,LFC.id("firebox"),TYPE); }
    static void open(ServerPlayer player,FireboxData box)
    {
        player.openMenu(new ExtendedMenuProvider<BlockPos>() {
            @Override public BlockPos getScreenOpeningData(ServerPlayer p) { return box.getBlockPos(); }
            @Override public Component getDisplayName() { return Component.translatable("block.tfc.firebox"); }
            @Override public FireboxMenu createMenu(int id,Inventory inventory,Player p) { return new FireboxMenu(id,inventory,box.getBlockPos(),box); }
        });
    }
    private FireboxMenu(int id,Inventory inventory,BlockPos pos) { this(id,inventory,pos,null); }
    private FireboxMenu(int id,Inventory inventory,BlockPos pos,FireboxData box)
    {
        super(TYPE,id); this.box=box; this.pos=pos;
        SimpleContainer slots=box==null?new SimpleContainer(16):box.inventory; meters=box==null?new SimpleContainerData(3):box.meters; addDataSlots(meters);
        for(int i=0;i<16;i++)
        {
            int slot=i; addSlot(new Slot(slots,i,62+18*(i%4),19+18*(i/4),Slot.Section.FUEL) {
                @Override public boolean mayPlace(ItemStack stack) { return (box==null || !box.reserved(slot)) && Fuel.get(stack)!=null; }
                @Override public int getMaxStackSize() { return 1; }
                @Override public boolean mayPickup(Player player) { return box==null || !box.reserved(slot); }
            });
        }
        addStandardInventorySlots(inventory,8,120);
    }
    @Override public boolean stillValid(Player player) { return box==null || !box.isRemoved() && player.level().getBlockEntity(pos)==box && player.isWithinBlockInteractionRange(pos,4); }
    @Override public ItemStack quickMoveStack(Player player,int index)
    {
        if(!stillValid(player) || index<0 || index>=slots.size()) return ItemStack.EMPTY;
        Slot slot=getSlot(index); ItemStack stack=slot.getItem(); if(stack.isEmpty()) return ItemStack.EMPTY; ItemStack result=stack.copy();
        if(index<16 ? !moveItemStackTo(stack,16,slots.size(),false) : !getSlot(0).mayPlace(stack) || !moveItemStackTo(stack,0,16,false)) return ItemStack.EMPTY;
        if(stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged(); slot.onTake(player,stack); return result;
    }
}

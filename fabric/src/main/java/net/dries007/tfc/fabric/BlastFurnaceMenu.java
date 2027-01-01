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

final class BlastFurnaceMenu extends AbstractContainerMenu
{
    private static final ExtendedMenuType<BlastFurnaceMenu,BlockPos> TYPE=new ExtendedMenuType<>(BlastFurnaceMenu::new,BlockPos.STREAM_CODEC);
    final SimpleContainerData meters; private final BlastFurnaceData data; final BlockPos pos;
    static void register() { Registry.register(BuiltInRegistries.MENU,LFC.id("blast_furnace"),TYPE); }
    static void open(ServerPlayer player,BlastFurnaceData data)
    {
        player.openMenu(new ExtendedMenuProvider<BlockPos>() {
            @Override public BlockPos getScreenOpeningData(ServerPlayer p) { return data.getBlockPos(); }
            @Override public Component getDisplayName() { return Component.translatable("block.tfc.blast_furnace"); }
            @Override public BlastFurnaceMenu createMenu(int id,Inventory inv,Player p) { return new BlastFurnaceMenu(id,inv,data.getBlockPos(),data); }
        });
    }
    private BlastFurnaceMenu(int id,Inventory inv,BlockPos pos) { this(id,inv,pos,null); }
    private BlastFurnaceMenu(int id,Inventory inv,BlockPos pos,BlastFurnaceData data)
    {
        super(TYPE,id); this.pos=pos; this.data=data; var item=data==null?new SimpleContainer(1):data.inventory;
        meters=data==null?new SimpleContainerData(7):data.meters; addDataSlots(meters);
        addSlot(new Slot(item,0,152,17,Slot.Section.FUEL) {
            @Override public boolean mayPlace(ItemStack stack) { return stack.is(BlastFurnace.TUYERES) && (data==null || !data.reserved()); }
            @Override public boolean mayPickup(Player player) { return data==null || !data.reserved(); }
            @Override public int getMaxStackSize() { return 1; }
        });
        addStandardInventorySlots(inv,8,104);
    }
    @Override public boolean stillValid(Player p) { return data==null || !data.isRemoved() && p.level().getBlockEntity(pos)==data && p.isWithinBlockInteractionRange(pos,4); }
    @Override public ItemStack quickMoveStack(Player p,int index)
    {
        if(!stillValid(p) || index<0 || index>=slots.size()) return ItemStack.EMPTY;
        Slot slot=getSlot(index); ItemStack stack=slot.getItem(); if(stack.isEmpty()) return ItemStack.EMPTY; ItemStack copy=stack.copy();
        if(index==0 ? !moveItemStackTo(stack,1,slots.size(),false) : !getSlot(0).mayPlace(stack) || !moveItemStackTo(stack,0,1,false)) return ItemStack.EMPTY;
        if(stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged(); slot.onTake(p,stack); return copy;
    }
}

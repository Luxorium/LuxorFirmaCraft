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
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

final class NestMenu extends AbstractContainerMenu
{
    private static final ExtendedMenuType<NestMenu,BlockPos> TYPE=new ExtendedMenuType<>(NestMenu::new,BlockPos.STREAM_CODEC);
    private final BlockPos pos;
    private final NestBox.Data box;
    static void register() { Registry.register(BuiltInRegistries.MENU,LFC.id("nest_box"),TYPE); }
    static void open(ServerPlayer player,NestBox.Data box)
    {
        PestAnimal.opened(player.level(),box.getBlockPos(),box.inventory,player);
        player.openMenu(new ExtendedMenuProvider<BlockPos>() {
            @Override public BlockPos getScreenOpeningData(ServerPlayer viewer) { return box.getBlockPos(); }
            @Override public Component getDisplayName() { return Component.translatable("block.tfc.nest_box"); }
            @Override public NestMenu createMenu(int id,Inventory inventory,Player viewer) { return new NestMenu(id,inventory,box.getBlockPos(),box); }
        });
    }
    private NestMenu(int id,Inventory inventory,BlockPos pos) { this(id,inventory,pos,null); }
    private NestMenu(int id,Inventory player,BlockPos pos,NestBox.Data box)
    {
        super(TYPE,id); this.pos=pos; this.box=box;
        SimpleContainer contents=box==null?new SimpleContainer(4):box.inventory;
        for(int i=0;i<4;i++)
        {
            int x=71+(i%2)*18, y=23+(i/2)*18;
            addSlot(new Slot(contents,i,x,y,Slot.Section.INPUT) {
                @Override public int getMaxStackSize() { return 1; }
                @Override public int getMaxStackSize(ItemStack item) { return 1; }
                @Override public boolean mayPlace(ItemStack item) { return box==null?item.has(NestEgg.TYPE):box.editable() && box.accepts(item); }
                @Override public boolean mayPickup(Player player) { return box==null || box.editable(); }
            });
        }
        addStandardInventorySlots(player,8,84);
    }
    @Override public boolean stillValid(Player player)
    { return box==null || !box.isRemoved() && box.editable() && player.level().getBlockEntity(pos)==box && player.isWithinBlockInteractionRange(pos,4); }
    @Override public ItemStack quickMoveStack(Player player,int index)
    {
        if (!stillValid(player) || index<0 || index>=slots.size()) return ItemStack.EMPTY;
        Slot slot=getSlot(index); ItemStack stack=slot.getItem(); if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack original=stack.copy();
        if (index<4) { if (!moveItemStackTo(stack,4,slots.size(),false)) return ItemStack.EMPTY; }
        else
        {
            // Vanilla stops after the first empty slot. A nest has four single-item
            // slots, so continue while each pass makes measurable progress.
            boolean moved = false;
            while (!stack.isEmpty())
            {
                int before = stack.getCount();
                if (!moveItemStackTo(stack,0,4,false) || stack.getCount() >= before) break;
                moved = true;
            }
            if (!moved) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player,stack); return original;
    }
}

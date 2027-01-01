/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

final class CrucibleMenu extends AbstractContainerMenu
{
    private static final ExtendedMenuType<CrucibleMenu,BlockPos> TYPE=new ExtendedMenuType<>(CrucibleMenu::new,BlockPos.STREAM_CODEC);
    final SimpleContainerData meters;
    private final CrucibleData data;
    private final BlockPos pos;
    record PourFaster(int menuId,int slot) implements CustomPacketPayload
    {
        static final Type<PourFaster> TYPE=new Type<>(LFC.id("pour_faster"));
        static final StreamCodec<io.netty.buffer.ByteBuf,PourFaster> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,PourFaster::menuId,ByteBufCodecs.VAR_INT,PourFaster::slot,PourFaster::new);
        @Override public Type<PourFaster> type() { return TYPE; }
    }
    static void register()
    {
        Registry.register(BuiltInRegistries.MENU,LFC.id("crucible"),TYPE);
        PayloadTypeRegistry.serverboundPlay().register(PourFaster.TYPE,PourFaster.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(PourFaster.TYPE,(packet,context)->{
            if(context.player().containerMenu instanceof CrucibleMenu open && open.containerId==packet.menuId() && open.data!=null && open.stillValid(context.player())) open.data.pourFaster(packet.slot());
        });
    }
    static void open(ServerPlayer player,CrucibleData data)
    {
        player.openMenu(new ExtendedMenuProvider<BlockPos>() {
            @Override public BlockPos getScreenOpeningData(ServerPlayer viewer) { return data.getBlockPos(); }
            @Override public Component getDisplayName() { return Component.translatable("block.tfc.crucible"); }
            @Override public CrucibleMenu createMenu(int id,Inventory inventory,Player viewer) { return new CrucibleMenu(id,inventory,data.getBlockPos(),data); }
        });
    }
    private CrucibleMenu(int id,Inventory inventory,BlockPos pos) { this(id,inventory,pos,null); }
    private CrucibleMenu(int id,Inventory inventory,BlockPos pos,CrucibleData data)
    {
        super(TYPE,id); this.data=data; this.pos=pos;
        SimpleContainer contents=data==null ? new SimpleContainer(CrucibleData.SLOTS) : data.inventory;
        meters=data==null ? new SimpleContainerData(3) : data.meters; addDataSlots(meters);
        for(int i=0;i<CrucibleData.INPUTS;i++)
        {
            final int slot=i;
            addSlot(new Slot(contents,i,26+(i%3)*18,82+(i/3)*18,Slot.Section.INPUT) {
                @Override public boolean mayPlace(ItemStack stack)
                {
                    if(data!=null && (!data.ready() || data.reserved(slot))) return false;
                    return data==null ? stack.getItem() instanceof MoldItem || Casting.isVessel(stack) || Metals.heat(stack)!=null || stack.has(HeatComponent.TYPE) : data.validInput(stack);
                }
                @Override public int getMaxStackSize() { return 1; }
                @Override public boolean mayPickup(Player player) { return data==null || data.ready() && !data.reserved(slot); }
            });
        }
        addSlot(new Slot(contents,CrucibleData.OUTPUT,152,100,Slot.Section.RESULT) {
            @Override public boolean mayPlace(ItemStack stack) { return (data==null || data.ready() && !data.reserved(CrucibleData.OUTPUT)) && (stack.getItem() instanceof MoldItem || Casting.isVessel(stack)); }
            @Override public int getMaxStackSize() { return 1; }
            @Override public boolean mayPickup(Player player) { return data==null || data.ready() && !data.reserved(CrucibleData.OUTPUT); }
        });
        addStandardInventorySlots(inventory,8,139);
    }
    @Override public boolean stillValid(Player player) { return data==null || !data.isRemoved() && player.level().getBlockEntity(pos)==data && player.isWithinBlockInteractionRange(pos,4); }
    @Override public ItemStack quickMoveStack(Player player,int index)
    {
        if(!stillValid(player) || index<0 || index>=slots.size()) return ItemStack.EMPTY;
        Slot slot=getSlot(index); ItemStack stack=slot.getItem(); if(stack.isEmpty() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack original=stack.copy();
        if(index<CrucibleData.SLOTS) { if(!moveItemStackTo(stack,CrucibleData.SLOTS,slots.size(),false)) return ItemStack.EMPTY; }
        else if((stack.getItem() instanceof MoldItem || Casting.isVessel(stack)) && moveItemStackTo(stack,CrucibleData.OUTPUT,CrucibleData.SLOTS,false)) { }
        else if(!moveItemStackTo(stack,0,CrucibleData.INPUTS,false)) return ItemStack.EMPTY;
        if(stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged(); slot.onTake(player,stack); return original;
    }
}

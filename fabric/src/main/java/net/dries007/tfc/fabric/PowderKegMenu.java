/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
final class PowderKegMenu extends AbstractContainerMenu {
    static final ExtendedMenuType<PowderKegMenu,BlockPos> TYPE=new ExtendedMenuType<>(PowderKegMenu::new,BlockPos.STREAM_CODEC);
    static void register(){Registry.register(BuiltInRegistries.MENU,LFC.id("powderkeg"),TYPE);}
    static void open(ServerPlayer player,PowderKegData data){
        player.openMenu(new ExtendedMenuProvider<BlockPos>(){
            public BlockPos getScreenOpeningData(ServerPlayer viewer){return data.getBlockPos();}
            public Component getDisplayName(){return data.name();}
            public PowderKegMenu createMenu(int id,Inventory inventory,Player viewer){return new PowderKegMenu(id,inventory,data.getBlockPos(),data);}
        });
    }
    final BlockPos pos; final PowderKegData data; final SimpleContainerData status=new SimpleContainerData(1);
    private PowderKegMenu(int id,Inventory player,BlockPos pos){this(id,player,pos,null);}
    PowderKegMenu(int id,Inventory player,BlockPos pos,PowderKegData data){
        super(TYPE,id);this.pos=pos;this.data=data;Container container=data==null?new SimpleContainer(12):data;
        if(data!=null)status.set(0,data.sealed()?1:0);addDataSlots(status);
        for(int y=0;y<3;y++) for(int x=0;x<4;x++){int slot=x*3+y;
            addSlot(new Slot(container,slot,25+x*18,19+y*18,Slot.Section.INPUT){
                @Override public boolean mayPlace(ItemStack stack){return !sealed() && (data==null?stack.is(PowderKeg.FUEL):data.canPlaceItem(slot,stack));}
                @Override public boolean mayPickup(Player p){return !sealed();}
            });
        }
        addStandardInventorySlots(player,8,84);
    }
    boolean sealed(){return data==null?status.get(0)!=0:data.sealed();}
    @Override public void broadcastChanges(){if(data!=null)status.set(0,data.sealed()?1:0);super.broadcastChanges();}
    @Override public boolean clickMenuButton(Player player,int button){if(button!=0||data==null||!(player.level() instanceof ServerLevel level)||!stillValid(player)||!data.ready())return false;data.seal(level,!data.sealed());broadcastChanges();return true;}
    @Override public boolean stillValid(Player player){return data==null||!data.isRemoved()&&player.level().getBlockEntity(pos)==data&&player.isWithinBlockInteractionRange(pos,4);}
    @Override public void clicked(int slot,int button,ContainerInput input,Player player){if(!stillValid(player)||sealed()&&slot>=0&&slot<12)return;super.clicked(slot,button,input,player);}
    @Override public ItemStack quickMoveStack(Player player,int index){if(!stillValid(player)||sealed()||index<0||index>=slots.size())return ItemStack.EMPTY;Slot slot=getSlot(index);ItemStack source=slot.getItem();if(source.isEmpty())return ItemStack.EMPTY;ItemStack copy=source.copy();if(index<12?!moveItemStackTo(source,12,slots.size(),false):!moveItemStackTo(source,0,12,false))return ItemStack.EMPTY;if(source.isEmpty())slot.set(ItemStack.EMPTY);else slot.setChanged();slot.onTake(player,source);return copy;}
}

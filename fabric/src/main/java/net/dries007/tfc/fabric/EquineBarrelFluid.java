/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import java.util.Iterator;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorageUtil;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
/** Fill a held container from the mount's actual transactional barrel item. */
final class EquineBarrelFluid {
    static boolean fill(DonkeyPort horse,Player player,InteractionHand hand){
        var slot=new SingleStackStorage(){
            @Override protected ItemStack getStack(){return horse.pack();}
            @Override protected void setStack(ItemStack value){horse.setPack(value);}
        };
        var barrel=ContainerItemContext.ofSingleSlot(slot).find(FluidStorage.ITEM);if(barrel==null)return false;
        Storage<FluidVariant> source=new Storage<>() {
            @Override public long insert(FluidVariant resource,long amount,TransactionContext transaction){return 0;}
            @Override public long extract(FluidVariant resource,long amount,TransactionContext transaction){return barrel.extract(resource,amount,transaction);}
            @Override public Iterator<StorageView<FluidVariant>> iterator(){return barrel.iterator();}
            @Override public boolean supportsInsertion(){return false;}
            @Override public boolean supportsExtraction(){return barrel.supportsExtraction();}
        };
        return FluidStorageUtil.interactWithFluidStorage(source,player,hand);
    }
    private EquineBarrelFluid(){}
}

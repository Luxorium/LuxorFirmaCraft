/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.function.BiConsumer;
import net.dries007.tfc.fabric.PowderKegExplosionHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
/** TFC filters the shuffled block list at finalization, after vanilla ray tracing. */
@Mixin(ServerExplosion.class)
abstract class PowderKegExplosionMixin {
    @WrapOperation(method="interactWithBlocks",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/block/state/BlockState;onExplosionHit(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/Explosion;Ljava/util/function/BiConsumer;)V"))
    private void tfc$finalizePowderKegBlock(BlockState state,ServerLevel level,BlockPos pos,Explosion explosion,BiConsumer<ItemStack,BlockPos> drops,Operation<Void> original){
        if(PowderKegExplosionHooks.allow(explosion,state))original.call(state,level,pos,explosion,drops);
    }
}

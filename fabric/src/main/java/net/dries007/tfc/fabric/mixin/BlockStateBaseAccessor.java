/* Adapted from TerraFirmaCraft, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BlockBehaviour.BlockStateBase.class)
public interface BlockStateBaseAccessor
{
    @Mutable @Accessor("requiresCorrectToolForDrops")
    void tfc$requiresTool(boolean required);
}

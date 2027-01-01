/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.world.level.block.state.BlockState;

/** The port's TFC leaves and thatch are rain-blocking, even without full collision. */
public final class RainBlocking
{
    public static boolean blocks(BlockState state)
    {
        if (state.getBlock() instanceof RainBlockingBlock || WorldRules.holdsVines(state)) return true;
        var id = state.getBlock().builtInRegistryHolder().key().identifier();
        return id.getNamespace().equals("tfc") && id.getPath().equals("thatch");
    }
    private RainBlocking() {}
}

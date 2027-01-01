/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.function.Predicate;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Restores 1.21's per-state blocksMotion test for TFC-owned blocks. */
public final class TFCHeightmaps
{
    public static Predicate<BlockState> adapt(Heightmap.Types type, Predicate<BlockState> nativePredicate)
    {
        if (type != Heightmap.Types.OCEAN_FLOOR && type != Heightmap.Types.OCEAN_FLOOR_WG
            && type != Heightmap.Types.MOTION_BLOCKING && type != Heightmap.Types.MOTION_BLOCKING_NO_LEAVES)
            return nativePredicate;
        final boolean includeFluids = type == Heightmap.Types.MOTION_BLOCKING || type == Heightmap.Types.MOTION_BLOCKING_NO_LEAVES;
        final boolean excludeLeaves = type == Heightmap.Types.MOTION_BLOCKING_NO_LEAVES;
        return state -> {
            // This predicate runs per block during generation. Read the bound holder directly.
            final var id = state.getBlock().builtInRegistryHolder().key().identifier();
            if (type == Heightmap.Types.MOTION_BLOCKING && RainBlocking.blocks(state)) return true;
            if (!id.getNamespace().equals(LFC.MOD_ID)) return nativePredicate.test(state);
            return (state.isSolid() || (includeFluids && (id.getPath().equals("thatch") || !state.getFluidState().isEmpty())))
                && (!excludeLeaves || !(state.getBlock() instanceof LeavesBlock));
        };
    }
    private TFCHeightmaps() {}
}

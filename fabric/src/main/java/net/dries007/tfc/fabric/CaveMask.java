/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.BitSet;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;

/** Transient AIR carving mask. Bits follow upstream: x + 16*z + 256*(y-minY). */
final class CaveMask
{
    record Snapshot(int minY, BitSet bits) {}
    private static final class Attachments
    {
        private static final AttachmentType<Snapshot> AIR = AttachmentRegistry.create(LFC.id("worldgen_air_carving_mask"));
    }

    static void register() { Attachments.AIR.identifier(); }
    static int index(int x, int y, int z, int minY) { return ((y - minY) << 8) | ((z & 15) << 4) | (x & 15); }
    static void set(ChunkAccess chunk, int minY, BitSet bits) { actual(chunk).setAttached(Attachments.AIR, new Snapshot(minY, (BitSet) bits.clone())); }
    static void clear(ChunkAccess chunk) { actual(chunk).removeAttached(Attachments.AIR); }

    static Snapshot get(ChunkAccess chunk)
    {
        chunk = actual(chunk);
        final Snapshot saved = chunk.getAttached(Attachments.AIR);
        if (saved != null) return saved;
        // A partially generated chunk can be reloaded after the transient mask was lost.
        // Reconstruct from cave air and buried fluids; this cannot restore mask cells
        // overwritten by later structures and is therefore only a fallback.
        final int minY = chunk.getMinY(), maxY = chunk.getMaxY();
        final BitSet bits = new BitSet((maxY - minY + 1) * 256);
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        final int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++)
        {
            boolean solid = false;
            for (int y = maxY; y >= minY; y--)
            {
                final var state = chunk.getBlockState(cursor.set(x0 + x, y, z0 + z));
                if (!state.isAir() && state.getFluidState().isEmpty()) solid = true;
                if (solid && (state.is(Blocks.CAVE_AIR) || !state.getFluidState().isEmpty())) bits.set(index(x,y,z,minY));
            }
        }
        final Snapshot reconstructed = new Snapshot(minY, bits);
        chunk.setAttached(Attachments.AIR, reconstructed);
        return reconstructed;
    }

    private static ChunkAccess actual(ChunkAccess chunk)
    { return chunk instanceof ImposterProtoChunk impostor ? impostor.getWrapped() : chunk; }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Drives an aligned bellows from the upstream crankshaft linkage. */
final class MechanicalCrankshaftDrive
{
    static void tick(ServerLevel level, BlockPos pos, BlockState state, HeatingCrankshaft.Data data)
    {
        var rotation = data.mechanicalNode().rotation();
        if (rotation == null || rotation.positiveSpeed() <= 0) { data.justPushed = false; return; }
        Direction facing = state.getValue(HeatingCrankshaft.FACING);
        BlockPos shaftPos = pos.relative(facing), bellowsPos = shaftPos.relative(facing);
        if (!level.hasChunkAt(shaftPos) || !level.hasChunkAt(bellowsPos)) return;
        BlockState shaft = level.getBlockState(shaftPos), bellows = level.getBlockState(bellowsPos);
        if (shaft.getBlock() != state.getBlock() || shaft.getValue(HeatingCrankshaft.PART) != HeatingCrankshaft.Part.SHAFT
            || shaft.getValue(HeatingCrankshaft.FACING) != facing || !(bellows.getBlock() instanceof Bellows)
            || bellows.getValue(BlockStateProperties.HORIZONTAL_FACING) != facing) return;
        float angle = net.dries007.tfc.fabric.rotation.Rotation.angle(rotation, 1f);
        if (facing == Direction.NORTH || facing == Direction.EAST) angle = Mth.TWO_PI - angle;
        angle = (angle + Mth.PI) % Mth.TWO_PI;
        int quadrant = Math.clamp((int) (angle / Mth.HALF_PI), 0, 3);
        float unit = quadrant == 0 || quadrant == 3 ? angle : quadrant == 1 ? Mth.PI - angle : angle - Mth.PI;
        float cb = .25f * Mth.sin(unit), oc = .25f * Mth.cos(unit);
        float ch = Mth.sqrt(.75f * .75f - cb * cb);
        float length = 1.5f - ch + (quadrant == 1 || quadrant == 2 ? oc : -oc);
        float extension = Math.max(0, 1.0f - length);
        if (extension > .45f && !data.justPushed && data.lastPushed + 20 < level.getGameTime())
        {
            BlockPos target = bellowsPos.relative(facing);
            boolean found = false, accepted = false;
            for (BlockPos candidate : new BlockPos[]{target, target.below()})
                if (level.getBlockEntity(candidate) instanceof BellowsConsumer consumer)
                {
                    found = true;
                    if (consumer.canAcceptAir()) { consumer.intakeAir(200); accepted = true; }
                }
            if (!found || accepted)
            {
                data.justPushed = true;
                data.lastPushed = level.getGameTime() - 20 + Math.max(20, (int) (.8f * Mth.TWO_PI / rotation.speed()));
                data.setChanged();
                if (level.getBlockEntity(bellowsPos) instanceof Bellows.Data bellowsData) bellowsData.pushed(level);
            }
        }
        else if (data.justPushed) data.justPushed = false;
    }
    private MechanicalCrankshaftDrive() {}
}

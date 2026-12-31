/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

final class BerryData extends BlockEntity
{
    BlockPos stem;
    long tick = Integer.MIN_VALUE, picked = Integer.MIN_VALUE;
    int growths = 24;
    BerryData(BlockEntityType<?> type, BlockPos pos, BlockState state)
    {
        super(type, pos, state);
        stem = pos;
    }
    @Override protected void loadAdditional(ValueInput in)
    {
        super.loadAdditional(in);
        tick = in.getLongOr("tick", Integer.MIN_VALUE);
        picked = in.getLongOr("lastPickedTick", Integer.MIN_VALUE);
        stem = BlockPos.of(in.getLongOr("stemPos", worldPosition.asLong()));
        growths = in.getIntOr("growthsRemaining", 24);
    }
    @Override protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out);
        out.putLong("tick", tick);
        out.putLong("lastPickedTick", picked);
        out.putLong("stemPos", stem.asLong());
        if (getType() == BerryPlants.berryType) out.putInt("growthsRemaining", growths);
    }
}

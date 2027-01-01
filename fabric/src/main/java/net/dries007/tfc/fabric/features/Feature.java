/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelWriter;
import net.minecraft.world.level.block.state.BlockState;

/** A feature type with a separate configuration, as TFC's sources expect. {@link Configured} is what the game sees. */
public abstract class Feature<C extends FeatureConfiguration>
{
    public Feature(Codec<C> codec) {}

    public abstract boolean place(FeaturePlaceContext<C> context);

    protected void setBlock(LevelWriter level, BlockPos pos, BlockState state) { level.setBlock(pos, state, 3); }
}

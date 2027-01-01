/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import com.mojang.serialization.Codec;
import net.minecraft.world.level.block.state.BlockState;

public class BlockStateConfiguration implements FeatureConfiguration
{
    public static final Codec<BlockStateConfiguration> CODEC = Codecs.BLOCK_STATE.fieldOf("state").xmap(BlockStateConfiguration::new, c -> c.state).codec();
    public final BlockState state;
    public BlockStateConfiguration(BlockState state) { this.state = state; }
}

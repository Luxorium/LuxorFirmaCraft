/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.codec.RegistryCodecs;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.FluidState;

public class SpringConfiguration implements FeatureConfiguration
{
    public static final Codec<SpringConfiguration> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        Support.FLUID_STATE.fieldOf("state").forGetter(c -> c.state),
        Codec.BOOL.optionalFieldOf("requires_block_below", true).forGetter(c -> c.requiresBlockBelow),
        Codec.INT.optionalFieldOf("rock_count", 4).forGetter(c -> c.rockCount),
        Codec.INT.optionalFieldOf("hole_count", 1).forGetter(c -> c.holeCount),
        RegistryCodecs.holderSet(Registries.BLOCK).fieldOf("valid_blocks").forGetter(c -> c.validBlocks)
    ).apply(instance, SpringConfiguration::new));
    public final FluidState state;
    public final boolean requiresBlockBelow;
    public final int rockCount, holeCount;
    public final HolderSet<Block> validBlocks;

    public SpringConfiguration(FluidState state, boolean requiresBlockBelow, int rockCount, int holeCount, HolderSet<Block> validBlocks)
    {
        this.state = state;
        this.requiresBlockBelow = requiresBlockBelow;
        this.rockCount = rockCount;
        this.holeCount = holeCount;
        this.validBlocks = validBlocks;
    }
}

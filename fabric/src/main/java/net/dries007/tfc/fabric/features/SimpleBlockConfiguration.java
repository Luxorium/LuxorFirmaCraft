/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;

public record SimpleBlockConfiguration(Holder<BlockStateProvider> provider) implements FeatureConfiguration
{
    public static final Codec<SimpleBlockConfiguration> CODEC = BlockStateProvider.CODEC.fieldOf("to_place").xmap(SimpleBlockConfiguration::new, SimpleBlockConfiguration::provider).codec();
    public BlockStateProvider toPlace() { return provider.value(); }
}

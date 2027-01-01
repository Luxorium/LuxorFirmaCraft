/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import java.util.stream.Stream;
import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

public class SimpleRandomFeatureConfiguration implements FeatureConfiguration
{
    public static final Codec<SimpleRandomFeatureConfiguration> CODEC = ExtraCodecs.nonEmptyHolderSet(PlacedFeature.LIST_CODEC).fieldOf("features")
        .xmap(SimpleRandomFeatureConfiguration::new, c -> c.features).codec();
    public final HolderSet<PlacedFeature> features;
    public SimpleRandomFeatureConfiguration(HolderSet<PlacedFeature> features) { this.features = features; }
    @Override public Stream<Holder<net.minecraft.world.level.levelgen.feature.Feature>> features() { return features.stream().flatMap(f -> f.value().getFeatures()); }
}

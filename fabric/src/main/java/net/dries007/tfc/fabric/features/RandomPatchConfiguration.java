/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import java.util.stream.Stream;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

public record RandomPatchConfiguration(int tries, int xzSpread, int ySpread, Holder<PlacedFeature> feature) implements FeatureConfiguration
{
    public static final Codec<RandomPatchConfiguration> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        ExtraCodecs.POSITIVE_INT.optionalFieldOf("tries", 128).forGetter(RandomPatchConfiguration::tries),
        ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("xz_spread", 7).forGetter(RandomPatchConfiguration::xzSpread),
        ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("y_spread", 3).forGetter(RandomPatchConfiguration::ySpread),
        PlacedFeature.CODEC.fieldOf("feature").forGetter(RandomPatchConfiguration::feature)
    ).apply(instance, RandomPatchConfiguration::new));
    @Override public Stream<Holder<net.minecraft.world.level.levelgen.feature.Feature>> features() { return feature.value().getFeatures(); }
}

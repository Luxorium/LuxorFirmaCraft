/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import com.mojang.serialization.Codec;
import net.dries007.tfc.fabric.WorldTypes;

/** The three coral shapes, which TFC builds on top of vanilla classes that no longer exist. */
final class Coral extends Feature<NoneFeatureConfiguration>
{
    private final String shape;
    Coral(Codec<NoneFeatureConfiguration> codec, String shape) { super(codec); this.shape = shape; }
    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) { return WorldTypes.coral(shape, context.level(), context.random(), context.origin()); }
}

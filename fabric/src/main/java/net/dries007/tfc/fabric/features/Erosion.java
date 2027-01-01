/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import com.mojang.serialization.Codec;
import net.dries007.tfc.fabric.WorldTypes;

final class Erosion extends Feature<NoneFeatureConfiguration>
{
    Erosion(Codec<NoneFeatureConfiguration> codec) { super(codec); }
    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context)
    { return WorldTypes.erode(context.level(), context.chunkGenerator(), context.random(), context.origin()); }
}

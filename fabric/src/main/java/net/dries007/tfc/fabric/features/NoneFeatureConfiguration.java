/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;

public enum NoneFeatureConfiguration implements FeatureConfiguration
{
    INSTANCE;
    public static final Codec<NoneFeatureConfiguration> CODEC = MapCodec.unitCodec(INSTANCE);
}

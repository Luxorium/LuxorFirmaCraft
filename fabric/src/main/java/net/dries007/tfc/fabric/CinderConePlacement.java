/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import com.mojang.serialization.MapCodec;

import net.dries007.tfc.fabric.world.Seed;
import net.dries007.tfc.fabric.world.volcano.CenteredFeatureNoise;
import net.dries007.tfc.fabric.world.volcano.CenteredFeatureNoiseSampler;

public class CinderConePlacement extends CenterOrDistanceToPlacement<CenteredFeatureNoiseSampler>
{
    public static final MapCodec<CinderConePlacement> CODEC = codec(CinderConePlacement::new);

    public CinderConePlacement(boolean center, float minEasing, float maxEasing)
    {
        super(center, minEasing, maxEasing);
    }

    @Override
    public MapCodec<CinderConePlacement> codec()
    {
        return CODEC;
    }

    @Override
    protected CenteredFeatureNoiseSampler createContext(Seed seed)
    {
        return CenteredFeatureNoise.cinder(seed);
    }
}

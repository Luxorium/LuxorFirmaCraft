/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric.carver;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.util.valueproviders.FloatProvider;
import net.minecraft.util.valueproviders.FloatProviders;
import net.minecraft.util.valueproviders.TrapezoidFloat;
import net.minecraft.util.valueproviders.VeryBiasedToBottomInt;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.CarverOutput;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.carver.CaveWorldCarver;

public record TFCCaveCarver(CarverSettings settings, FloatProvider horizontalRadiusMultiplier,
                            FloatProvider verticalRadiusMultiplier, FloatProvider floorLevel) implements TFCConfiguredCarver
{
    public static final MapCodec<TFCCaveCarver> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        CarverSettings.CODEC.forGetter(TFCCaveCarver::settings),
        FloatProviders.CODEC.fieldOf("horizontal_radius_multiplier").forGetter(TFCCaveCarver::horizontalRadiusMultiplier),
        FloatProviders.CODEC.fieldOf("vertical_radius_multiplier").forGetter(TFCCaveCarver::verticalRadiusMultiplier),
        FloatProviders.codec(-1, 1).fieldOf("floor_level").forGetter(TFCCaveCarver::floorLevel)
    ).apply(instance, TFCCaveCarver::new));

    private CaveWorldCarver delegate()
    {
        return new CaveWorldCarver(settings.probability(), settings.y(), VeryBiasedToBottomInt.of(0, 14),
            TrapezoidFloat.of(0, 3, 1), true, settings.yScale(), horizontalRadiusMultiplier,
            verticalRadiusMultiplier, ConstantFloat.of(1), floorLevel);
    }

    @Override public boolean isStartChunk(RandomSource random) { return random.nextFloat() < settings.probability(); }
    @Override public boolean carve(VerticalAnchor.Context context, RandomSource random, ChunkPos target, ChunkPos origin, CarverOutput output)
    { return delegate().carve(context, random, target, origin, output); }
    @Override public MapCodec<TFCCaveCarver> codec() { return CODEC; }
}

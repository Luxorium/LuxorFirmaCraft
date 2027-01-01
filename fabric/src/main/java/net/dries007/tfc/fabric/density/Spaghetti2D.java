/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric.density;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.util.Interval;
import net.minecraft.world.level.levelgen.densityfunction.*;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

public record Spaghetti2D(DensityFunction rarityModulator, DensityFunction thicknessModulator,
                          DensityFunction elevationModulator, Holder<NormalNoise> noise) implements DensityFunction
{
    public static final MapCodec<Spaghetti2D> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        DensityFunction.CODEC.fieldOf("rarity").forGetter(Spaghetti2D::rarityModulator),
        DensityFunction.CODEC.fieldOf("thickness").forGetter(Spaghetti2D::thicknessModulator),
        DensityFunction.CODEC.fieldOf("elevation").forGetter(Spaghetti2D::elevationModulator),
        NormalNoise.CODEC.fieldOf("noise").forGetter(Spaghetti2D::noise)
    ).apply(instance, Spaghetti2D::new));

    @Override
    public DensitySampler compileSampler(CompileContext context)
    {
        final DensitySampler rarity = rarityModulator.compileSampler(context);
        final DensitySampler thickness = thicknessModulator.compileSampler(context);
        final DensitySampler elevation = elevationModulator.compileSampler(context);
        final var noiseSampler = context.createNoiseSampler(noise);
        return new DensitySampler()
        {
            @Override
            public float sampleValue(SamplerContext sampleContext, int x, int y, int z)
            {
                final double value = rarity.sampleValue(sampleContext, x, y, z);
                final double scale = value < -0.75 ? 0.5 : value < -0.5 ? 0.75 : value < 0.5 ? 1 : value < 0.75 ? 2 : 3;
                final double rarityNoise = noiseSampler.get(x / scale, y / scale, z / scale);
                final double thicknessValue = thickness.sampleValue(sampleContext, x, y, z);
                final double elevationValue = elevation.sampleValue(sampleContext, x, y, z);
                final double left = Math.abs(elevationValue - y / 8.0) - thicknessValue;
                final double right = Math.abs(scale * rarityNoise) - 0.083D * thicknessValue;
                return (float) Math.clamp(Math.max(left * left * left, right), -1.0, 1.0);
            }

            @Override
            public void sampleVolume(SamplerContext sampleContext, DensityBuffer buffer, DensityVolume volume)
            {
                DensitySampler.sampleVolumeNaive(sampleContext, buffer, volume, this);
            }
        };
    }

    @Override public DensityFunction rewriteChildren(DfRewriteRule rule)
    {
        return new Spaghetti2D(rule.rewrite(rarityModulator), rule.rewrite(thicknessModulator), rule.rewrite(elevationModulator), noise);
    }
    @Override public Interval range() { return Interval.of(-1, 1); }
    @Override public int domainAxes() { return ALL_AXES; }
    @Override public MapCodec<Spaghetti2D> codec() { return CODEC; }
}

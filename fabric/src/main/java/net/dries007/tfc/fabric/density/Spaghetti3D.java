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

public record Spaghetti3D(DensityFunction rarityModulator, DensityFunction thicknessModulator,
                          Holder<NormalNoise> noise1, Holder<NormalNoise> noise2) implements DensityFunction
{
    public static final MapCodec<Spaghetti3D> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        DensityFunction.CODEC.fieldOf("rarity").forGetter(Spaghetti3D::rarityModulator),
        DensityFunction.CODEC.fieldOf("thickness").forGetter(Spaghetti3D::thicknessModulator),
        NormalNoise.CODEC.fieldOf("noise1").forGetter(Spaghetti3D::noise1),
        NormalNoise.CODEC.fieldOf("noise2").forGetter(Spaghetti3D::noise2)
    ).apply(instance, Spaghetti3D::new));

    @Override
    public DensitySampler compileSampler(CompileContext context)
    {
        final DensitySampler rarity = rarityModulator.compileSampler(context);
        final DensitySampler thickness = thicknessModulator.compileSampler(context);
        final var first = context.createNoiseSampler(noise1);
        final var second = context.createNoiseSampler(noise2);
        return new DensitySampler()
        {
            @Override
            public float sampleValue(SamplerContext sampleContext, int x, int y, int z)
            {
                final double value = rarity.sampleValue(sampleContext, x, y, z);
                final double scale = value < -0.5 ? 0.75 : value < 0 ? 1 : value < 0.5 ? 1.5 : 2;
                final double thicknessValue = thickness.sampleValue(sampleContext, x, y, z);
                final double value1 = first.get(x / scale, y / scale, z / scale);
                final double value2 = second.get(x / scale, y / scale, z / scale);
                return (float) Math.clamp(Math.max(Math.abs(scale * value1), Math.abs(scale * value2)) - thicknessValue, -1.0, 1.0);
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
        return new Spaghetti3D(rule.rewrite(rarityModulator), rule.rewrite(thicknessModulator), noise1, noise2);
    }
    @Override public Interval range() { return Interval.of(-1, 1); }
    @Override public int domainAxes() { return ALL_AXES; }
    @Override public MapCodec<Spaghetti3D> codec() { return CODEC; }
}

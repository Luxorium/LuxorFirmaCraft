/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric.carver;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.FloatProvider;
import net.minecraft.util.valueproviders.FloatProviders;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.CarverOutput;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.carver.CanyonWorldCarver;

public record TFCCanyonCarver(CarverSettings settings, FloatProvider verticalRotation, Shape shape) implements TFCConfiguredCarver
{
    public static final MapCodec<TFCCanyonCarver> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        CarverSettings.CODEC.forGetter(TFCCanyonCarver::settings),
        FloatProviders.CODEC.fieldOf("vertical_rotation").forGetter(TFCCanyonCarver::verticalRotation),
        Shape.CODEC.fieldOf("shape").forGetter(TFCCanyonCarver::shape)
    ).apply(instance, TFCCanyonCarver::new));

    public record Shape(FloatProvider distanceFactor, FloatProvider thickness, int widthSmoothness,
                        FloatProvider horizontalRadiusFactor, float verticalRadiusDefaultFactor, float verticalRadiusCenterFactor)
    {
        static final Codec<Shape> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            FloatProviders.CODEC.fieldOf("distance_factor").forGetter(Shape::distanceFactor),
            FloatProviders.CODEC.fieldOf("thickness").forGetter(Shape::thickness),
            Codec.intRange(0, Integer.MAX_VALUE).fieldOf("width_smoothness").forGetter(Shape::widthSmoothness),
            FloatProviders.CODEC.fieldOf("horizontal_radius_factor").forGetter(Shape::horizontalRadiusFactor),
            Codec.FLOAT.fieldOf("vertical_radius_default_factor").forGetter(Shape::verticalRadiusDefaultFactor),
            Codec.FLOAT.fieldOf("vertical_radius_center_factor").forGetter(Shape::verticalRadiusCenterFactor)
        ).apply(instance, Shape::new));
    }

    private CanyonWorldCarver delegate()
    {
        return new CanyonWorldCarver(settings.probability(), settings.y(), verticalRotation,
            new CanyonWorldCarver.Shape(shape.distanceFactor(), shape.thickness(), shape.widthSmoothness(),
                shape.horizontalRadiusFactor(), shape.verticalRadiusDefaultFactor(), shape.verticalRadiusCenterFactor(), settings.yScale()));
    }

    @Override public boolean isStartChunk(RandomSource random) { return random.nextFloat() < settings.probability(); }
    @Override public boolean carve(VerticalAnchor.Context context, RandomSource random, ChunkPos target, ChunkPos origin, CarverOutput output)
    { return delegate().carve(context, random, target, origin, output); }
    @Override public MapCodec<TFCCanyonCarver> codec() { return CODEC; }
}

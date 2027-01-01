/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric.carver;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.codec.RegistryCodecs;
import net.minecraft.util.valueproviders.FloatProvider;
import net.minecraft.util.valueproviders.FloatProviders;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.heightproviders.HeightProvider;

public record CarverSettings(float probability, HeightProvider y, FloatProvider yScale, VerticalAnchor lavaLevel,
                             CarverDebugSettings debug, HolderSet<Block> replaceable)
{
    public static final MapCodec<CarverSettings> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        Codec.floatRange(0, 1).fieldOf("probability").forGetter(CarverSettings::probability),
        HeightProvider.CODEC.fieldOf("y").forGetter(CarverSettings::y),
        FloatProviders.CODEC.fieldOf("yScale").forGetter(CarverSettings::yScale),
        VerticalAnchor.CODEC.fieldOf("lava_level").forGetter(CarverSettings::lavaLevel),
        CarverDebugSettings.CODEC.optionalFieldOf("debug_settings", CarverDebugSettings.DEFAULT).forGetter(CarverSettings::debug),
        RegistryCodecs.holderSet(Registries.BLOCK).fieldOf("replaceable").forGetter(CarverSettings::replaceable)
    ).apply(instance, CarverSettings::new));
}

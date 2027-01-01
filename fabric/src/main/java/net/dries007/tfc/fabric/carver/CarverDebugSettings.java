/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric.carver;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public record CarverDebugSettings(boolean enabled, BlockState air, BlockState water, BlockState lava, BlockState barrier)
{
    public static final CarverDebugSettings DEFAULT = new CarverDebugSettings(false, Blocks.ACACIA_BUTTON.defaultBlockState(),
        Blocks.CANDLE.defaultBlockState(), Blocks.STAINED_GLASS.orange().defaultBlockState(), Blocks.GLASS.defaultBlockState());
    public static final Codec<CarverDebugSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        Codec.BOOL.optionalFieldOf("debug_mode", false).forGetter(CarverDebugSettings::enabled),
        BlockState.CODEC.optionalFieldOf("air_state", DEFAULT.air).forGetter(CarverDebugSettings::air),
        BlockState.CODEC.optionalFieldOf("water_state", DEFAULT.air).forGetter(CarverDebugSettings::water),
        BlockState.CODEC.optionalFieldOf("lava_state", DEFAULT.air).forGetter(CarverDebugSettings::lava),
        BlockState.CODEC.optionalFieldOf("barrier_state", DEFAULT.air).forGetter(CarverDebugSettings::barrier)
    ).apply(instance, CarverDebugSettings::new));
}

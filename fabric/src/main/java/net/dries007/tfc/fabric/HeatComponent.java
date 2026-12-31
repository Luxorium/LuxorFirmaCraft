/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Use the level clock explicitly so reading a tooltip never mutates a shared stack. */
record HeatComponent(float heatCapacity, float lastTemperature, long lastTick)
{
    static final Codec<HeatComponent> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.FLOAT.optionalFieldOf("capacity", 0f).forGetter(HeatComponent::heatCapacity),
        Codec.FLOAT.optionalFieldOf("temperature", 0f).forGetter(HeatComponent::lastTemperature),
        Codec.LONG.optionalFieldOf("tick", 0L).forGetter(HeatComponent::lastTick)
    ).apply(i, HeatComponent::new));

    static final StreamCodec<ByteBuf, HeatComponent> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.FLOAT, HeatComponent::heatCapacity,
        ByteBufCodecs.FLOAT, HeatComponent::lastTemperature,
        ByteBufCodecs.VAR_LONG, HeatComponent::lastTick,
        HeatComponent::new
    );

    static final DataComponentType<HeatComponent> TYPE = DataComponentType.<HeatComponent>builder()
        .persistent(CODEC).networkSynchronized(STREAM_CODEC).build();

    static void register()
    {
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LFC.id("heat"), TYPE);
    }

    static void setTemperature(ItemStack stack, Level level, float temperature)
    {
        final Metals.Heat definition = Metals.heat(stack);
        if (temperature <= 0 || definition == null) stack.remove(TYPE);
        else stack.set(TYPE, new HeatComponent(definition.capacity(), temperature, level.getGameTime()));
    }

    float temperature(long now)
    {
        return heatCapacity > 0 ? HeatCapability.adjustTemp(lastTemperature, heatCapacity, now - lastTick) : lastTemperature;
    }
}

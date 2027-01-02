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
import net.minecraft.server.level.ServerLevel;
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
        final HeatComponent previous = stack.get(TYPE);
        final Metals.Heat definition = Metals.heat(stack);
        final Casting.Charge charge = stack.get(Casting.METAL);
        final boolean vessel = Casting.isVessel(stack);
        if (previous == null && definition == null && charge == null && !vessel && !(stack.getItem() instanceof MoldItem)) return;
        final float capacity = charge != null ? charge.capacity(level, vessel)
            : vessel || stack.getItem() instanceof MoldItem ? 1.2f + Casting.solidCapacity(stack)
            : previous == null ? 0f : previous.heatCapacity;
        if (charge != null)
            stack.set(Casting.METAL, Casting.Charge.at(level, charge.alloy(), Math.max(0, temperature), level.getGameTime(), charge.solids()));
        final long now = level instanceof ServerLevel server ? CalendarSystem.playerTicks(server) : level.getGameTime();
        stack.set(TYPE, temperature <= 0 ? new HeatComponent(capacity, 0f, 0L) : new HeatComponent(capacity, temperature, now));
    }

    float capacity(ItemStack stack)
    {
        if (heatCapacity == -1f) return Float.POSITIVE_INFINITY;
        if (heatCapacity != 0f) return heatCapacity;
        final Metals.Heat definition = Metals.heat(stack);
        return definition == null || definition.capacity() <= 0 ? Float.POSITIVE_INFINITY : definition.capacity();
    }

    float temperature(ItemStack stack, long now)
    {
        if (lastTick == -1) return lastTemperature;
        final float capacity = capacity(stack);
        return capacity > 0 ? HeatCapability.adjustTemp(lastTemperature, capacity, now - lastTick) : lastTemperature;
    }

    /** Resolve the upstream "now" sentinel and retain the heat component when it cools. */
    void update(ItemStack stack, long now)
    {
        if (lastTick == -1)
            stack.set(TYPE, new HeatComponent(heatCapacity, lastTemperature, now));
        else if (lastTemperature > 0 && temperature(stack, now) <= 0)
            stack.set(TYPE, new HeatComponent(heatCapacity, 0f, 0L));
    }
}

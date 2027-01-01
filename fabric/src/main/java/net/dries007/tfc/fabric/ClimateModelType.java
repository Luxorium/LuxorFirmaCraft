/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

/** The public, client-safe representation of a climate model type. */
public record ClimateModelType<T extends ClimateModel>(StreamCodec<ByteBuf, T> codec) {}

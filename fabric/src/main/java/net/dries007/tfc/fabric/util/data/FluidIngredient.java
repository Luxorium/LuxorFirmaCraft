/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric.util.data;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;

public record FluidIngredient(List<Either<Identifier, TagKey<Fluid>>> entries)
{
    private static final Codec<Either<Identifier, TagKey<Fluid>>> ENTRY = Codec.either(
        Identifier.CODEC.fieldOf("fluid").codec(), TagKey.codec(Registries.FLUID).fieldOf("tag").codec());

    public static final Codec<FluidIngredient> CODEC = Codec.either(ENTRY, ENTRY.listOf())
        .xmap(e -> new FluidIngredient(e.map(List::of, list -> list)), i -> Either.right(i.entries));

    public static final StreamCodec<RegistryFriendlyByteBuf, FluidIngredient> STREAM_CODEC =
        ByteBufCodecs.either(Identifier.STREAM_CODEC, TagKey.streamCodec(Registries.FLUID))
            .apply(ByteBufCodecs.list()).map(FluidIngredient::new, FluidIngredient::entries).cast();

    public Set<Fluid> fluids()
    {
        final Set<Fluid> fluids = new LinkedHashSet<>();
        for (var entry : entries)
        {
            entry.ifLeft(id -> BuiltInRegistries.FLUID.getOptional(id).ifPresent(fluids::add));
            entry.ifRight(tag -> BuiltInRegistries.FLUID.get(tag)
                .ifPresent(set -> set.forEach(holder -> fluids.add(holder.value()))));
        }
        return fluids;
    }

    public boolean test(Fluid fluid)
    {
        final Holder<Fluid> holder = fluid.builtInRegistryHolder();
        for (var entry : entries)
        {
            if (entry.map(id -> id.equals(BuiltInRegistries.FLUID.getKey(fluid)), holder::is)) return true;
        }
        return false;
    }
}

/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.Set;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import net.fabricmc.fabric.api.recipe.v1.sync.RecipeSynchronization;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Sends TFC recipes to clients, as Minecraft 1.21.1 did, so recipe viewers can show them on any server. */
final class RecipeSync
{
    /** World rules that no recipe viewer lists. */
    private static final Set<String> SERVER_ONLY = Set.of("collapse", "landslide");

    static void register()
    {
        for (var entry : BuiltInRegistries.RECIPE_SERIALIZER.entrySet())
        {
            final var id = entry.getKey().identifier();
            if (id.getNamespace().equals("tfc") && !SERVER_ONLY.contains(id.getPath()))
                RecipeSynchronization.synchronizeRecipeSerializer(entry.getValue());
        }
    }

    /** Keeps true and false intact in recipes that carry their source JSON. The usual NBT form turns them into numbers. */
    static <T> StreamCodec<RegistryFriendlyByteBuf, T> json(Codec<T> codec)
    {
        return StreamCodec.of(
            (buffer, value) -> ByteBufCodecs.STRING_UTF8.encode(buffer, codec.encodeStart(buffer.registries().createSerializationContext(JsonOps.INSTANCE), value).getOrThrow().toString()),
            buffer -> codec.parse(buffer.registries().createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(ByteBufCodecs.STRING_UTF8.decode(buffer))).getOrThrow());
    }

    private RecipeSync() {}
}

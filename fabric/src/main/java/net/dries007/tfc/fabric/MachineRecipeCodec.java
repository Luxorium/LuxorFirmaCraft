/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import net.minecraft.resources.RegistryOps;

/** Preserves upstream recipe fields while decoding with the active registry lookup. */
final class MachineRecipeCodec
{
    static <R> MapCodec<R> create(String type, String[] fields, BiFunction<JsonObject, DynamicOps<JsonElement>, R> parser,
        Function<R, JsonObject> writer)
    {
        return new MapCodec<>() {
            @Override public <T> DataResult<R> decode(DynamicOps<T> ops, MapLike<T> input)
            {
                try
                {
                    JsonElement value = ops.convertTo(JsonOps.INSTANCE, ops.createMap(input.entries()));
                    if (!value.isJsonObject()) return DataResult.error(() -> "Expected " + type + " recipe object");
                    JsonObject json = value.getAsJsonObject();
                    if (json.has("type") && !type.equals(json.get("type").getAsString()))
                        return DataResult.error(() -> "Wrong serializer type for " + type);
                    json.addProperty("type", type);
                    DynamicOps<JsonElement> jsonOps = ops instanceof RegistryOps<?> registry ? registry.withParent(JsonOps.INSTANCE) : JsonOps.INSTANCE;
                    R recipe = parser.apply(json, jsonOps);
                    return recipe == null ? DataResult.error(() -> "Unsupported or invalid " + type + " recipe") : DataResult.success(recipe);
                }
                catch (RuntimeException error) { return DataResult.error(() -> "Invalid " + type + " recipe: " + error.getMessage()); }
            }
            @Override public <T> RecordBuilder<T> encode(R value, DynamicOps<T> ops, RecordBuilder<T> prefix)
            {
                for (var entry : writer.apply(value).entrySet())
                    if (!entry.getKey().equals("type")) prefix.add(entry.getKey(), JsonOps.INSTANCE.convertTo(ops, entry.getValue()));
                return prefix;
            }
            @Override public <T> Stream<T> keys(DynamicOps<T> ops) { return Stream.of(fields).map(ops::createString); }
        };
    }
    private MachineRecipeCodec() {}
}

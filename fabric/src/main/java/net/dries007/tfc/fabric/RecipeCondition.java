/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** An extra predicate for one ingredient, preserving source JSON for datapacks. */
record RecipeCondition(int index, JsonElement ingredient)
{
    private static final Codec<JsonElement> JSON = Codec.PASSTHROUGH.xmap(value -> value.convert(JsonOps.INSTANCE).getValue(), value -> new Dynamic<>(JsonOps.INSTANCE, value));
    static final Codec<RecipeCondition> CODEC = RecordCodecBuilder.<RecipeCondition>create(i -> i.group(
        Codec.intRange(0, 8).fieldOf("index").forGetter(RecipeCondition::index),
        JSON.fieldOf("ingredient").forGetter(RecipeCondition::ingredient)
    ).apply(i, RecipeCondition::new)).validate(value -> RecipeIngredient.supports(value.ingredient)
        ? DataResult.success(value) : DataResult.error(() -> "Unsupported recipe ingredient predicate"));
    static final StreamCodec<ByteBuf, RecipeCondition> STREAM = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, RecipeCondition::index,
        ByteBufCodecs.STRING_UTF8.map(JsonParser::parseString, JsonElement::toString), RecipeCondition::ingredient,
        RecipeCondition::new);
}

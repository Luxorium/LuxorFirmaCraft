/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

record CastingRecipe(JsonElement mold, Fluid fluid, RecipeOutput result, float chance) implements Recipe<CastingRecipe.Input>
{
    private static final Codec<JsonElement> MOLD_CODEC = Codec.PASSTHROUGH.xmap(
        value -> value.convert(JsonOps.INSTANCE).getValue(), value -> new Dynamic<>(JsonOps.INSTANCE, value));
    private static final StreamCodec<io.netty.buffer.ByteBuf, JsonElement> MOLD_STREAM =
        ByteBufCodecs.STRING_UTF8.map(JsonParser::parseString, JsonElement::toString);
    record Fluid(String fluid, int amount)
    {
        static final Codec<Fluid> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("fluid").forGetter(Fluid::fluid),
            Codec.intRange(1, Integer.MAX_VALUE).fieldOf("amount").forGetter(Fluid::amount)).apply(i, Fluid::new));
        static final StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Fluid> STREAM = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, Fluid::fluid, ByteBufCodecs.VAR_INT, Fluid::amount, Fluid::new);
    }
    static final RecipeType<CastingRecipe> TYPE = new RecipeType<>() {};
    private static final MapCodec<CastingRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        MOLD_CODEC.fieldOf("mold").forGetter(CastingRecipe::mold),
        Fluid.CODEC.fieldOf("fluid").forGetter(CastingRecipe::fluid),
        RecipeOutput.CODEC.fieldOf("result").forGetter(CastingRecipe::result),
        Codec.floatRange(0, 1).optionalFieldOf("break_chance", 1f).forGetter(CastingRecipe::chance)
    ).apply(i, CastingRecipe::new));
    static final StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, CastingRecipe> STREAM = StreamCodec.composite(
        MOLD_STREAM, CastingRecipe::mold, Fluid.STREAM, CastingRecipe::fluid,
        RecipeOutput.STREAM, CastingRecipe::result, ByteBufCodecs.FLOAT, CastingRecipe::chance, CastingRecipe::new);
    private static final RecipeSerializer<CastingRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, STREAM);
    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_TYPE, LFC.id("casting"), TYPE);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("casting"), SERIALIZER);
    }
    record Input(ItemStack stack, String metal) implements RecipeInput
    {
        @Override public ItemStack getItem(int slot) { if (slot != 0) throw new IndexOutOfBoundsException(slot); return stack; }
        @Override public int size() { return 1; }
    }
    @Override public boolean matches(Input input, Level level)
    {
        final Casting.Charge charge = input.stack().get(Casting.METAL);
        return charge != null && charge.amount() >= fluid.amount()
            && PotteryQuernRecipe.matches(mold, input.stack(), level)
            && fluid.fluid().equals(String.valueOf(MetalAlloy.fluidId(input.metal())));
    }
    @Override public ItemStack assemble(Input input) { return result.apply(input.stack(), RecipeContext.level()); }
    @Override public RecipeSerializer<CastingRecipe> getSerializer() { return SERIALIZER; }
    @Override public RecipeType<CastingRecipe> getType() { return TYPE; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}

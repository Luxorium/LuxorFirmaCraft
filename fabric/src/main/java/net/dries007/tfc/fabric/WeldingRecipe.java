/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Locale;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

record WeldingRecipe(Ingredient first, Ingredient second, int tier, ItemStackTemplate result, Behavior bonus) implements Recipe<WeldingRecipe.Input>
{
    enum Behavior implements StringRepresentable
    {
        COPY_BEST, COPY_WORST, IGNORE;
        static final Codec<Behavior> CODEC = StringRepresentable.fromValues(Behavior::values);
        static final StreamCodec<ByteBuf, Behavior> STREAM = ByteBufCodecs.BYTE.map(index -> values()[index], value -> (byte) value.ordinal());
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }
    static final RecipeType<WeldingRecipe> TYPE = new RecipeType<>() {};
    private static final MapCodec<WeldingRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Ingredient.CODEC.fieldOf("first_input").forGetter(WeldingRecipe::first),
        Ingredient.CODEC.fieldOf("second_input").forGetter(WeldingRecipe::second),
        Codec.INT.optionalFieldOf("tier", 0).forGetter(WeldingRecipe::tier),
        ItemStackTemplate.CODEC.fieldOf("result").forGetter(WeldingRecipe::result),
        Behavior.CODEC.optionalFieldOf("bonus", Behavior.IGNORE).forGetter(WeldingRecipe::bonus)
    ).apply(i, WeldingRecipe::new));
    static final StreamCodec<RegistryFriendlyByteBuf, WeldingRecipe> STREAM = StreamCodec.composite(
        Ingredient.CONTENTS_STREAM_CODEC, WeldingRecipe::first, Ingredient.CONTENTS_STREAM_CODEC, WeldingRecipe::second,
        ByteBufCodecs.VAR_INT, WeldingRecipe::tier, ItemStackTemplate.STREAM_CODEC, WeldingRecipe::result,
        Behavior.STREAM, WeldingRecipe::bonus, WeldingRecipe::new);
    private static final RecipeSerializer<WeldingRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, STREAM);

    static void register()
    {
        Identifier id = Identifier.fromNamespaceAndPath("tfc", "welding");
        Registry.register(BuiltInRegistries.RECIPE_TYPE, id, TYPE);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id, SERIALIZER);
    }
    record Input(ItemStack first, ItemStack second) implements RecipeInput
    {
        @Override public ItemStack getItem(int slot) { return switch (slot) { case 0 -> first; case 1 -> second; default -> throw new IndexOutOfBoundsException(slot); }; }
        @Override public int size() { return 2; }
    }
    @Override public boolean matches(Input input, Level level)
    {
        return first.test(input.first()) && second.test(input.second()) || first.test(input.second()) && second.test(input.first());
    }
    @Override public ItemStack assemble(Input input)
    {
        ItemStack output = result.create();
        return bonus == Behavior.IGNORE ? output : ForgingBonus.copyWeldBonus(input.first(), input.second(), output, bonus == Behavior.COPY_BEST);
    }
    @Override public RecipeSerializer<WeldingRecipe> getSerializer() { return SERIALIZER; }
    @Override public RecipeType<WeldingRecipe> getType() { return TYPE; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}

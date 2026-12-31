/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

/** Directly decodes upstream glassworking recipes, including unresolved output IDs. */
record GlassworkingRecipe(Batch batch, List<Identifier> operations, Result result) implements Recipe<GlassworkingRecipe.Input>
{
    record Batch(String item, String tag)
    {
        static final Codec<Batch> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("item", "").forGetter(Batch::item),
            Codec.STRING.optionalFieldOf("tag", "").forGetter(Batch::tag)).apply(i, Batch::new));
        boolean matches(ItemStack stack)
        {
            Identifier id = Identifier.tryParse(item.isEmpty() ? tag : item);
            return id != null && !stack.isEmpty() && (item.isEmpty() ? stack.is(TagKey.create(Registries.ITEM, id)) : id.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())));
        }
    }
    record Result(String id, int count)
    {
        static final Codec<Result> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("id").forGetter(Result::id), Codec.INT.optionalFieldOf("count", 1).forGetter(Result::count)).apply(i, Result::new));
        ItemStack create()
        {
            Identifier name = Identifier.tryParse(id);
            return name == null || count <= 0 ? ItemStack.EMPTY : BuiltInRegistries.ITEM.getOptional(name).map(item -> new ItemStack(item, count)).orElse(ItemStack.EMPTY);
        }
    }
    static final RecipeType<GlassworkingRecipe> TYPE = new RecipeType<>() {};
    private static final MapCodec<GlassworkingRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Batch.CODEC.fieldOf("batch").forGetter(GlassworkingRecipe::batch),
        Identifier.CODEC.listOf().fieldOf("operations").forGetter(GlassworkingRecipe::operations),
        Result.CODEC.fieldOf("result").forGetter(GlassworkingRecipe::result)).apply(i, GlassworkingRecipe::new));
    private static final RecipeSerializer<GlassworkingRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, ByteBufCodecs.fromCodecWithRegistriesTrusted(CODEC.codec()));
    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_TYPE, LFC.id("glassworking"), TYPE);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("glassworking"), SERIALIZER);
    }
    record Input(ItemStack stack) implements RecipeInput
    {
        @Override public ItemStack getItem(int slot) { if (slot != 0) throw new IndexOutOfBoundsException(slot); return stack; }
        @Override public int size() { return 1; }
    }
    @Override public boolean matches(Input input, Level level)
    {
        GlassOperations glass = input.stack.getOrDefault(GlassOperations.TYPE, GlassOperations.EMPTY);
        return batch.matches(glass.batch()) && operations.equals(glass.steps());
    }
    @Override public ItemStack assemble(Input input) { return result.create(); }
    @Override public RecipeSerializer<GlassworkingRecipe> getSerializer() { return SERIALIZER; }
    @Override public RecipeType<GlassworkingRecipe> getType() { return TYPE; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}

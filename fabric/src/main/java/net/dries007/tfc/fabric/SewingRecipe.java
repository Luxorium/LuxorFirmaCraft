/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

/** Original TFC sewing pattern format: five 9-wide stitch rows and four 8-wide cloth rows. */
record SewingRecipe(List<String> stitches, List<String> squares, ItemStackTemplate result) implements Recipe<SewingRecipe.Input>
{
    private static Codec<List<String>> rows(int width,int height,boolean cloth) {
        return Codec.STRING.listOf(height,height).validate(rows -> {
            if(rows.stream().anyMatch(row -> row.length()!=width || cloth && !row.chars().allMatch(c -> c==' ' || c=='B' || c=='W')))
                return DataResult.error(()->"Invalid sewing pattern dimensions or cloth character");
            return DataResult.success(List.copyOf(rows));
        });
    }
    private static final MapCodec<SewingRecipe> CODEC=RecordCodecBuilder.mapCodec(i->i.group(
        rows(9,5,false).fieldOf("stitches").forGetter(SewingRecipe::stitches),
        rows(8,4,true).fieldOf("squares").forGetter(SewingRecipe::squares),
        ItemStackTemplate.CODEC.fieldOf("result").forGetter(SewingRecipe::result)).apply(i,SewingRecipe::new));
    static final RecipeType<SewingRecipe> TYPE=new RecipeType<>() {};
    static final RecipeSerializer<SewingRecipe> SERIALIZER=new RecipeSerializer<>(CODEC,ByteBufCodecs.fromCodecWithRegistriesTrusted(CODEC.codec()));
    static void register() { Registry.register(BuiltInRegistries.RECIPE_TYPE,LFC.id("sewing"),TYPE); Registry.register(BuiltInRegistries.RECIPE_SERIALIZER,LFC.id("sewing"),SERIALIZER); }
    int square(int index) { return switch(squares.get(index/8).charAt(index%8)) { case 'B'->0; case 'W'->1; default->-1; }; }
    int stitch(int index) { return stitches.get(index/9).charAt(index%9)==' ' ? 0 : 1; }
    record Input(int[] cloth,int[] stitches) implements RecipeInput {
        @Override public ItemStack getItem(int slot) { throw new IndexOutOfBoundsException(slot); }
        @Override public int size() { return 0; }
        @Override public boolean isEmpty() { return false; }
    }
    @Override public boolean matches(Input input,Level level) {
        if(input.cloth.length!=32 || input.stitches.length!=45) return false;
        for(int i=0;i<32;i++) if(input.cloth[i]!=square(i)) return false;
        for(int i=0;i<45;i++) if(input.stitches[i]!=stitch(i)) return false;
        return true;
    }
    @Override public ItemStack assemble(Input input) { return result.create(); }
    @Override public RecipeSerializer<SewingRecipe> getSerializer() { return SERIALIZER; }
    @Override public RecipeType<SewingRecipe> getType() { return TYPE; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}

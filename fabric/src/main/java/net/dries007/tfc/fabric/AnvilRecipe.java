/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.List;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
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
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

record AnvilRecipe(Ingredient ingredient, int tier, List<AnvilRule> rules, boolean applyBonus, ItemStackTemplate result) implements Recipe<AnvilRecipe.Input>
{
    static final RecipeType<AnvilRecipe> TYPE = new RecipeType<>() {};
    private static final Codec<List<AnvilRule>> RULES = AnvilRule.CODEC.listOf().validate(rules -> AnvilRule.isConsistent(rules)
        ? DataResult.success(rules) : DataResult.error(() -> "Inconsistent anvil rules: " + rules));
    private static final MapCodec<AnvilRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Ingredient.CODEC.fieldOf("ingredient").forGetter(AnvilRecipe::ingredient),
        Codec.INT.optionalFieldOf("tier", 0).forGetter(AnvilRecipe::tier),
        RULES.fieldOf("rules").forGetter(AnvilRecipe::rules),
        Codec.BOOL.optionalFieldOf("apply_bonus", false).forGetter(AnvilRecipe::applyBonus),
        ItemStackTemplate.CODEC.fieldOf("result").forGetter(AnvilRecipe::result)
    ).apply(i, AnvilRecipe::new));
    static final StreamCodec<RegistryFriendlyByteBuf, AnvilRecipe> STREAM = StreamCodec.composite(
        Ingredient.CONTENTS_STREAM_CODEC, AnvilRecipe::ingredient, ByteBufCodecs.VAR_INT, AnvilRecipe::tier,
        AnvilRule.STREAM_CODEC.apply(ByteBufCodecs.list(3)), AnvilRecipe::rules,
        ByteBufCodecs.BOOL, AnvilRecipe::applyBonus, ItemStackTemplate.STREAM_CODEC, AnvilRecipe::result, AnvilRecipe::new);
    private static final RecipeSerializer<AnvilRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, STREAM);

    static void register()
    {
        Identifier id = Identifier.fromNamespaceAndPath("tfc", "anvil");
        Registry.register(BuiltInRegistries.RECIPE_TYPE, id, TYPE);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id, SERIALIZER);
    }

    record Input(ItemStack stack, int tier, long seed) implements RecipeInput
    {
        @Override public ItemStack getItem(int slot) { if (slot != 0) throw new IndexOutOfBoundsException(slot); return stack; }
        @Override public int size() { return 1; }
    }
    @Override public boolean matches(Input input, Level level) { return input.tier() >= tier && ingredient.test(input.stack()); }
    boolean workMatches(int work, long seed)
    {
        return Math.abs(work - target(seed)) <= TFCConfig.SERVER.anvilAcceptableWorkRange.get();
    }

    int target(long seed)
    {
        return 40 + new XoroshiroRandomSource(seed).forkPositional()
            .fromHashOf(BuiltInRegistries.ITEM.getKey(result.item().value())).nextInt(74);
    }
    @Override public ItemStack assemble(Input input) { return result.create(); }
    @Override public RecipeSerializer<AnvilRecipe> getSerializer() { return SERIALIZER; }
    @Override public RecipeType<AnvilRecipe> getType() { return TYPE; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}

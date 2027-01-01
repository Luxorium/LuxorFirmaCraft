/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Optional;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.world.item.crafting.RecipeManager;
import com.google.gson.JsonElement;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

record ScrapingRecipe(JsonElement ingredient, RecipeOutput result, Identifier inputTexture, Identifier outputTexture, Optional<RecipeOutput> extra) implements Recipe<ScrapingRecipe.Input> {
    static final RecipeType<ScrapingRecipe> TYPE = new RecipeType<>() {};
    private static final Map<RecipeManager, ScrapingRecipeIndex> INDICES = new WeakHashMap<>();
    private static final MapCodec<ScrapingRecipe> CODEC = RecordCodecBuilder.<ScrapingRecipe>mapCodec(i -> i.group(
        ExtraCodecs.JSON.fieldOf("ingredient").forGetter(ScrapingRecipe::ingredient),
        RecipeOutput.CODEC.fieldOf("result").forGetter(ScrapingRecipe::result),
        Identifier.CODEC.fieldOf("input_texture").forGetter(ScrapingRecipe::inputTexture),
        Identifier.CODEC.fieldOf("output_texture").forGetter(ScrapingRecipe::outputTexture),
        RecipeOutput.CODEC.optionalFieldOf("result_item").forGetter(ScrapingRecipe::extra)
    ).apply(i, ScrapingRecipe::new)).validate(r -> RecipeIngredient.supports(r.ingredient) ? DataResult.success(r) : DataResult.error(() -> "Unsupported scraping ingredient"));
    static final RecipeSerializer<ScrapingRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, ByteBufCodecs.fromCodecWithRegistriesTrusted(CODEC.codec()));
    static void register() {
        Registry.register(BuiltInRegistries.RECIPE_TYPE,LFC.id("scraping"),TYPE);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER,LFC.id("scraping"),SERIALIZER);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            if (success) invalidate(server.getRecipeManager());
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> invalidate(server.getRecipeManager()));
    }
    record Input(ItemStack stack, ServerLevel level) implements RecipeInput {
        @Override public ItemStack getItem(int slot) { if (slot != 0) throw new IndexOutOfBoundsException(slot); return stack; }
        @Override public int size() { return 1; }
    }
    static synchronized void invalidate(RecipeManager manager) { INDICES.remove(manager); }
    static synchronized ScrapingRecipeIndex index(RecipeManager manager) {
        return INDICES.computeIfAbsent(manager, source -> new ScrapingRecipeIndex(source.getRecipes().stream()
            .map(RecipeHolder::value).filter(ScrapingRecipe.class::isInstance).map(ScrapingRecipe.class::cast).toList()));
    }
    static ScrapingRecipe find(ItemStack item, ServerLevel level) {
        return index(level.getServer().getRecipeManager()).find(item, level);
    }
    @Override public boolean matches(Input input, Level level) { return RecipeIngredient.matches(ingredient,input.stack(),level instanceof ServerLevel server ? server : input.level()); }
    @Override public ItemStack assemble(Input input) { return result.apply(input.stack(),input.level()); }
    @Override public RecipeSerializer<ScrapingRecipe> getSerializer() { return SERIALIZER; }
    @Override public RecipeType<ScrapingRecipe> getType() { return TYPE; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}

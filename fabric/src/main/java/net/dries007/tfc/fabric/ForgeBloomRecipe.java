/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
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
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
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

/** Reloadable upstream bloomery recipe, including sized fluid and catalyst predicates. */
record ForgeBloomRecipe(JsonElement fluid, JsonElement catalyst, ItemStackTemplate result, int duration) implements Recipe<ForgeBloomRecipe.Input>
{
    private static final Codec<JsonElement> JSON = Codec.PASSTHROUGH.xmap(v -> v.convert(JsonOps.INSTANCE).getValue(), v -> new Dynamic<>(JsonOps.INSTANCE, v));
    private static final StreamCodec<io.netty.buffer.ByteBuf, JsonElement> JSON_STREAM = ByteBufCodecs.STRING_UTF8.map(JsonParser::parseString, JsonElement::toString);
    private static final MapCodec<ForgeBloomRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        JSON.fieldOf("fluid").forGetter(ForgeBloomRecipe::fluid), JSON.fieldOf("catalyst").forGetter(ForgeBloomRecipe::catalyst),
        ItemStackTemplate.CODEC.fieldOf("result").forGetter(ForgeBloomRecipe::result), Codec.intRange(1, Integer.MAX_VALUE).fieldOf("duration").forGetter(ForgeBloomRecipe::duration)).apply(i, ForgeBloomRecipe::new));
    private static final StreamCodec<RegistryFriendlyByteBuf, ForgeBloomRecipe> STREAM = StreamCodec.composite(
        JSON_STREAM, ForgeBloomRecipe::fluid, JSON_STREAM, ForgeBloomRecipe::catalyst,
        ItemStackTemplate.STREAM_CODEC, ForgeBloomRecipe::result, ByteBufCodecs.VAR_INT, ForgeBloomRecipe::duration, ForgeBloomRecipe::new);
    private static final RecipeSerializer<ForgeBloomRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, STREAM);
    static final RecipeType<ForgeBloomRecipe> TYPE = new RecipeType<>() {};
    static void register() { Registry.register(BuiltInRegistries.RECIPE_TYPE, LFC.id("bloomery"), TYPE); Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("bloomery"), SERIALIZER); }
    record Input(ItemStack stack) implements RecipeInput { @Override public ItemStack getItem(int i) { if (i != 0) throw new IndexOutOfBoundsException(i); return stack; } @Override public int size() { return 1; } }
    int fluidAmount() { return fluid.isJsonObject() && fluid.getAsJsonObject().has("amount") ? Math.max(1, fluid.getAsJsonObject().get("amount").getAsInt()) : 1; }
    int catalystAmount() { return catalyst.isJsonObject() && catalyst.getAsJsonObject().has("count") ? Math.max(1, catalyst.getAsJsonObject().get("count").getAsInt()) : 1; }
    boolean catalystMatches(ItemStack stack, Level level) { return PotteryQuernRecipe.matches(catalyst, stack, level); }
    int melt(ItemStack stack, ServerLevel level)
    {
        final var recipe = level.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE, new FirepitHeatingRecipe.Input(stack), level).map(h -> h.value()).orElse(null);
        if (recipe == null || recipe.output().fluid().isEmpty() || !fluid.isJsonObject()) return 0;
        final var obj = fluid.getAsJsonObject(); final var id = net.minecraft.resources.Identifier.tryParse(recipe.output().fluid());
        if (id == null) return 0;
        final var value = BuiltInRegistries.FLUID.getOptional(id).orElse(null);
        if (value == null) return 0;
        final boolean match = obj.has("fluid") && id.toString().equals(obj.get("fluid").getAsString())
            || obj.has("tag") && value.builtInRegistryHolder().is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID, net.minecraft.resources.Identifier.parse(obj.get("tag").getAsString())));
        if (!match) return 0;
        return recipe.useDurability() && stack.isDamageableItem() && stack.getMaxDamage() > 0
            ? (int) (recipe.output().amount() * (1f - (float) stack.getDamageValue() / stack.getMaxDamage())) : recipe.output().amount();
    }
    @Override public boolean matches(Input input, Level level) { return level instanceof ServerLevel server && melt(input.stack(), server) > 0; }
    @Override public ItemStack assemble(Input input) { return result.create(); }
    @Override public RecipeSerializer<ForgeBloomRecipe> getSerializer() { return SERIALIZER; }
    @Override public RecipeType<ForgeBloomRecipe> getType() { return TYPE; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}

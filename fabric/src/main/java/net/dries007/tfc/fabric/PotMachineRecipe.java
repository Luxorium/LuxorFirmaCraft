/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import com.google.gson.JsonObject;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

record PotMachineRecipe(JsonObject json, FirepitPotRecipes.Recipe value) implements Recipe<PotMachineRecipe.Input>
{
    static final RecipeType<PotMachineRecipe> TYPE = new RecipeType<>() {};
    private static final String[] FIELDS = {"ingredients", "fluid_ingredient", "duration", "temperature", "item_output", "fluid_output", "uses_all_fluid", "sealed_result", "unsealed_result", "texture"};
    private static RecipeSerializer<PotMachineRecipe> serializer(String type)
    {
        MapCodec<PotMachineRecipe> codec = MachineRecipeCodec.create(type, FIELDS,
            (json, ops) -> new PotMachineRecipe(json.deepCopy(), FirepitPotRecipes.parse(null, json, ops)), PotMachineRecipe::json);
        return new RecipeSerializer<>(codec, ByteBufCodecs.fromCodecWithRegistriesTrusted(codec.codec()));
    }
    static final RecipeSerializer<PotMachineRecipe> SIMPLE = serializer("tfc:pot"), SOUP = serializer("tfc:pot_soup"), JAM = serializer("tfc:pot_jam");
    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_TYPE, LFC.id("pot"), TYPE);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("pot"), SIMPLE);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("pot_soup"), SOUP);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("pot_jam"), JAM);
    }
    record Input(List<ItemStack> stacks, FluidVariant fluid, long amount, ServerLevel level) implements RecipeInput
    {
        Input { stacks = List.copyOf(stacks); }
        @Override public ItemStack getItem(int slot) { return stacks.get(slot); }
        @Override public int size() { return stacks.size(); }
        @Override public boolean isEmpty() { return stacks.stream().allMatch(ItemStack::isEmpty) && fluid.isBlank(); }
    }
    @Override public boolean matches(Input input, Level level)
    {
        return value.matches(input.stacks(), input.fluid(), input.amount(), level instanceof ServerLevel server ? server : input.level());
    }
    @Override public ItemStack assemble(Input input)
    {
        List<ItemStack> occupied = input.stacks().stream().filter(stack -> !stack.isEmpty()).toList();
        if (value.type().equals("tfc:pot_soup")) return input.level() == null ? ItemStack.EMPTY : FirepitPotData.makeSoup(input.level(), occupied);
        if (value.type().equals("tfc:pot_jam"))
        {
            Identifier id = Identifier.tryParse(value.unsealed());
            return id == null || value.servings() < 1 ? ItemStack.EMPTY : BuiltInRegistries.ITEM.getOptional(id)
                .map(item -> new ItemStack(item, value.servings())).orElse(ItemStack.EMPTY);
        }
        if (value.outputs().isEmpty()) return ItemStack.EMPTY; // Fluid-only output is exposed by value.outputFluid().
        return value.outputs().getFirst().applySingle(occupied.isEmpty() ? ItemStack.EMPTY : occupied.getFirst(), input.level(), occupied);
    }
    @Override public RecipeSerializer<PotMachineRecipe> getSerializer()
    {
        return switch (value.type()) { case "tfc:pot_soup" -> SOUP; case "tfc:pot_jam" -> JAM; default -> SIMPLE; };
    }
    @Override public RecipeType<PotMachineRecipe> getType() { return TYPE; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}

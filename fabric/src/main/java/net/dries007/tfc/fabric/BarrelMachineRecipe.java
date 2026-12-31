/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.google.gson.JsonObject;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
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

record BarrelMachineRecipe(JsonObject json, BarrelRecipes.Recipe value) implements Recipe<BarrelMachineRecipe.Input>
{
    static final RecipeType<BarrelMachineRecipe> SEALED_TYPE = new RecipeType<>() {}, INSTANT_TYPE = new RecipeType<>() {}, FLUID_TYPE = new RecipeType<>() {};
    private static final String[] FIELDS = {"duration", "input_fluid", "input_item", "output_item", "output_fluid", "sound", "primary_fluid", "added_fluid", "on_seal", "on_unseal"};
    private static RecipeSerializer<BarrelMachineRecipe> serializer(String type)
    {
        MapCodec<BarrelMachineRecipe> codec = MachineRecipeCodec.create(type, FIELDS, (json, ops) -> {
            BarrelRecipes.Recipe recipe = BarrelRecipes.parse(json, ops);
            return recipe == null ? null : new BarrelMachineRecipe(json.deepCopy(), recipe);
        }, BarrelMachineRecipe::json);
        return new RecipeSerializer<>(codec, ByteBufCodecs.fromCodecWithRegistriesTrusted(codec.codec()));
    }
    static final RecipeSerializer<BarrelMachineRecipe> SEALED = serializer("tfc:barrel_sealed"), INSTANT = serializer("tfc:barrel_instant"), FLUID = serializer("tfc:barrel_instant_fluid");
    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_TYPE, LFC.id("barrel_sealed"), SEALED_TYPE);
        Registry.register(BuiltInRegistries.RECIPE_TYPE, LFC.id("barrel_instant"), INSTANT_TYPE);
        Registry.register(BuiltInRegistries.RECIPE_TYPE, LFC.id("barrel_instant_fluid"), FLUID_TYPE);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("barrel_sealed"), SEALED);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("barrel_instant"), INSTANT);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("barrel_instant_fluid"), FLUID);
    }
    record Input(ItemStack stack, FluidVariant fluid, long amount, FluidVariant added, long addedAmount, ServerLevel level) implements RecipeInput
    {
        @Override public ItemStack getItem(int slot) { if (slot != 0) throw new IndexOutOfBoundsException(slot); return stack; }
        @Override public int size() { return 1; }
        @Override public boolean isEmpty() { return stack.isEmpty() && fluid.isBlank() && added.isBlank(); }
    }
    @Override public boolean matches(Input input, Level level)
    {
        ServerLevel server = level instanceof ServerLevel actual ? actual : input.level();
        if (!value.matches(input.stack(), input.fluid(), input.amount(), server)) return false;
        if (getType() == FLUID_TYPE)
            return input.addedAmount() >= value.addedAmount() && BarrelRecipes.matchesFluid(value.addedFluid(), value.addedTag(), input.added());
        return !value.instant() || value.inputItems() == 0 || value.outputFluid() == null
            || input.amount() / value.inputFluid() <= input.stack().getCount() / value.inputItems();
    }
    @Override public ItemStack assemble(Input input)
    {
        return value.outputItem() == null ? ItemStack.EMPTY : value.outputItem().apply(input.stack(), input.level());
    }
    @Override public RecipeSerializer<BarrelMachineRecipe> getSerializer()
    {
        return switch (json.get("type").getAsString()) { case "tfc:barrel_sealed" -> SEALED; case "tfc:barrel_instant_fluid" -> FLUID; default -> INSTANT; };
    }
    @Override public RecipeType<BarrelMachineRecipe> getType()
    {
        return switch (json.get("type").getAsString()) { case "tfc:barrel_sealed" -> SEALED_TYPE; case "tfc:barrel_instant_fluid" -> FLUID_TYPE; default -> INSTANT_TYPE; };
    }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}

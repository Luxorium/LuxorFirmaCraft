/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiCraftingRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.EmiWorldInteractionRecipe;
import dev.emi.emi.api.recipe.VanillaEmiRecipeCategories;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.Bounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.dries007.tfc.fabric.mixin.SurvivalContainerPositionAccessor;
import net.dries007.tfc.fabric.util.data.KnappingType;
import net.dries007.tfc.fabric.util.data.LampFuel;

/** EMI's optional Fabric entrypoint. Keep every registration local to the current reload. */
public final class EmiIntegration implements EmiPlugin
{
    @Override
    public void register(EmiRegistry registry)
    {
        final var level = Minecraft.getInstance().level;
        if (level == null) return;
        final Map<String, EmiRecipeCategory> categories = new LinkedHashMap<>();
        add(registry, categories, "heating", "firepit", "firepit", "grill", "charcoal_forge");
        add(registry, categories, "alloying", "crucible", "crucible", "ceramic/vessel", "#tfc:colored_vessels");
        add(registry, categories, "anvil", "metal/anvil/bronze", "#tfc:anvils");
        add(registry, categories, "welding", "metal/hammer/wrought_iron", "#tfc:anvils");
        add(registry, categories, "barrel", "wood/barrel/oak", "#tfc:barrels");
        add(registry, categories, "casting", "ceramic/ingot_mold", "#tfc:fired_molds");
        add(registry, categories, "bloomery", "bloomery", "bloomery");
        add(registry, categories, "blast_furnace", "blast_furnace", "blast_furnace", "#tfc:blast_furnace_tuyeres");
        add(registry, categories, "quern", "quern", "quern", "#tfc:quern_handstones");
        add(registry, categories, "loom", "burlap_cloth", "#tfc:looms", "power_loom");
        add(registry, categories, "scraping", "metal/knife/black_bronze", "#c:tools/knife");
        add(registry, categories, "chisel", "metal/chisel/black_bronze", "#c:tools/chisel");
        add(registry, categories, "glassworking", "blowpipe_with_glass", "#tfc:all_blowpipes", "gem_saw", "jacks");
        add(registry, categories, "sewing", "bone_needle", "#tfc:sewing_tables", "#tfc:sewing_needles");
        add(registry, categories, "pot", "pot", "pot");
        add(registry, categories, "lamp_fuel", "metal/lamp/blue_steel", "#tfc:lamps");
        station(registry, VanillaEmiRecipeCategories.CRAFTING, stacks("#tfc:workbenches"));

        final Map<Identifier, EmiRecipeCategory> knapping = new LinkedHashMap<>();
        KnappingType.MANAGER.getElements().forEach((id, type) -> {
            var category = new EmiRecipeCategory(id.withPath(id.getPath() + "_knapping"), EmiStack.of(type.icon().create()));
            knapping.put(id, category);
            registry.addCategory(category);
            station(registry, category, items(JeiStacks.items(type.inputItem().ingredient())));
        });

        // Fabric synchronizes the machine serializers separately from vanilla's recipe book.
        for (RecipeHolder<?> holder : level.recipeAccess().getSynchronizedRecipes().recipes())
        {
            switch (holder.value())
            {
                case AdvancedShapedRecipe recipe -> crafting(registry, holder.id().identifier(), CraftingExamples.of(recipe));
                case AdvancedShapelessRecipe recipe -> crafting(registry, holder.id().identifier(), CraftingExamples.of(recipe));
                case KnappingRecipe recipe -> {
                    var category = knapping.get(recipe.material());
                    if (category != null) registry.addRecipe(EmiPage.knapping(category, holder, recipe));
                }
                default -> {
                    var page = EmiPage.of(categories, holder);
                    if (page != null) registry.addRecipe(page);
                }
            }
        }
        for (var holder : JeiDisplayRecipe.all())
            if (holder.value() instanceof JeiDisplayRecipe recipe) crafting(registry, holder.id().identifier(), CraftingExamples.of(recipe));
        LampFuel.MANAGER.getElements().forEach((id, fuel) ->
            registry.addRecipe(EmiPage.lamp(categories.get("lamp_fuel"), id, fuel)));
        interactions(registry);
        EmiTransfers.register(registry);
        tabs(registry, InventoryScreen.class);
        tabs(registry, SurvivalInfoScreen.class);
        if (SurvivalHudConfig.creativeTabs) tabs(registry, CreativeModeInventoryScreen.class);
    }

    private static <T extends AbstractContainerScreen<?>> void tabs(EmiRegistry registry, Class<T> type)
    {
        registry.addExclusionArea(type, (screen, output) -> {
            var pos = (SurvivalContainerPositionAccessor) screen;
            for (var tab : SurvivalInventoryTabs.Tab.values())
                if (tab != SurvivalInventoryTabs.Tab.BOOK || SurvivalHudConfig.guideTab)
                    output.accept(new Bounds(pos.lfc$left() + 176, pos.lfc$top() + 4 + tab.ordinal() * 23, 22, 22));
        });
    }

    static EmiIngredient items(List<ItemStack> items)
    {
        var choices = items.stream().filter(stack -> !stack.isEmpty()).map(EmiStack::of).toList();
        if (choices.isEmpty()) return EmiStack.EMPTY;
        return choices.size() == 1 ? choices.getFirst() : EmiIngredient.of(choices, choices.getFirst().getAmount());
    }

    static EmiIngredient stacks(String name)
    {
        return name.startsWith("#") ? items(JeiStacks.tag(name.substring(1))) : EmiStack.of(JeiStacks.stack(name));
    }

    private static void add(EmiRegistry registry, Map<String, EmiRecipeCategory> categories, String name, String icon, String... stations)
    {
        var category = new EmiRecipeCategory(LFC.id(name), stacks(icon));
        registry.addCategory(category);
        categories.put(name, category);
        for (String station : stations) station(registry, category, stacks(station));
    }

    private static void station(EmiRegistry registry, EmiRecipeCategory category, EmiIngredient value)
    {
        if (!value.isEmpty()) registry.addWorkstation(category, value);
    }

    private static void crafting(EmiRegistry registry, Identifier id, CraftingExamples grid)
    {
        if (grid.outputs().isEmpty()) return;
        List<EmiIngredient> inputs = new ArrayList<>();
        if (grid.width() == 0) grid.inputs().forEach(entry -> inputs.add(items(entry)));
        else for (int y = 0; y < 3; y++) for (int x = 0; x < 3; x++)
            inputs.add(x < grid.width() && y < grid.height() ? items(grid.inputs().get(y * grid.width() + x)) : EmiStack.EMPTY);
        registry.removeRecipes(id);
        // Keep the output paired with the correct cutting, glass batch or other component-bearing input.
        boolean paired = grid.primary() >= 0 && grid.outputs().size() == grid.inputs().get(grid.primary()).size();
        int emitted = 0;
        var seen = new ArrayList<ItemStack>();
        for (var result : grid.outputs())
        {
            if (!result.isEmpty() && seen.stream().noneMatch(stack -> ItemStack.matches(stack, result))) seen.add(result);
        }
        if (seen.isEmpty()) return;
        if (seen.size() == 1 || !paired)
        {
            registry.addRecipe(new EmiCraftingRecipe(inputs, EmiStack.of(seen.getFirst()), id.withPath("/" + id.getPath()), grid.width() == 0));
            return;
        }
        int slot = grid.width() == 0 ? grid.primary() : grid.primary() / grid.width() * 3 + grid.primary() % grid.width();
        for (var result : seen)
        {
            var choices = new ArrayList<ItemStack>();
            for (int i = 0; i < grid.outputs().size(); i++)
                if (ItemStack.matches(result, grid.outputs().get(i))) choices.add(grid.inputs().get(grid.primary()).get(i));
            var variant = new ArrayList<>(inputs);
            variant.set(slot, items(choices));
            String suffix = emitted++ == 0 ? "" : "/variant_" + emitted;
            registry.addRecipe(new EmiCraftingRecipe(variant, EmiStack.of(result), id.withPath("/" + id.getPath() + suffix), grid.width() == 0));
        }
    }

    private static void use(EmiRegistry registry, String id, String result, EmiIngredient block, EmiIngredient... materials)
    {
        var output = JeiStacks.stack(result);
        if (output.isEmpty() || block.isEmpty()) return;
        var builder = EmiWorldInteractionRecipe.builder().id(LFC.id("/" + id)).rightInput(block, false).output(EmiStack.of(output));
        for (var ingredient : materials)
        {
            if (ingredient.isEmpty()) return;
            builder.leftInput(ingredient);
        }
        registry.addRecipe(builder.build());
    }

    private static void interactions(EmiRegistry registry)
    {
        use(registry, "build_firepit", "firepit", stacks("firestarter"), stacks("#tfc:firepit_logs"),
            stacks("#tfc:firepit_sticks").setAmount(4), stacks("#tfc:firepit_kindling"));
        use(registry, "build_grill", "grill", stacks("firepit"), stacks("wrought_iron_grill"));
        use(registry, "build_pot", "pot", stacks("firepit"), stacks("pot"));
        use(registry, "build_stove_pot", "stove_pot", stacks("stove"), stacks("pot"));
        use(registry, "daub_wattle", "wattle/unstained", stacks("wattle"), stacks("#c:rods/wooden").setAmount(4), stacks("daub"));
        List<ItemStack> wattle = new ArrayList<>();
        wattle.add(JeiStacks.stack("wattle/unstained"));
        for (DyeColor color : DyeColor.values()) wattle.add(JeiStacks.stack("wattle/" + color.getName()));
        for (DyeColor color : DyeColor.values())
        {
            var dye = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(color.getName() + "_dye"));
            use(registry, "dye_wattle/" + color.getName(), "wattle/" + color.getName(), items(wattle), EmiStack.of(dye));
        }
    }
}

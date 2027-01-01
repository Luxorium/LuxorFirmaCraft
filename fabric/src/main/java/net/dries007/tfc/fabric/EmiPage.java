/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import com.google.gson.JsonParser;
import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.render.EmiTexture;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.material.Fluid;
import net.dries007.tfc.fabric.util.data.KnappingType;
import net.dries007.tfc.fabric.util.data.LampFuel;

import static net.dries007.tfc.fabric.EmiIntegration.items;
import static net.dries007.tfc.fabric.EmiIntegration.stacks;

/** One EMI page per synchronized recipe. Amounts in EMI's Fabric API are droplets. */
final class EmiPage extends BasicEmiRecipe
{
    private final RecipeHolder<?> holder;
    private final List<Component> notes = new ArrayList<>();
    private final List<Component> hints = new ArrayList<>();
    private int tier;
    private boolean variableResult;

    private EmiPage(EmiRecipeCategory category, Identifier id, RecipeHolder<?> holder)
    {
        super(category, id, 156, 26);
        this.holder = holder;
    }

    static EmiPage of(Map<String, EmiRecipeCategory> categories, RecipeHolder<?> holder)
    {
        String category = switch (holder.value())
        {
            case FirepitHeatingRecipe heat -> "heating";
            case AlloyRecipe alloy -> "alloying";
            case AnvilRecipe anvil -> "anvil";
            case WeldingRecipe weld -> "welding";
            case BarrelMachineRecipe barrel -> "barrel";
            case CastingRecipe casting -> "casting";
            case ForgeBloomRecipe bloom -> "bloomery";
            case BlastRecipe blast -> "blast_furnace";
            case PotteryQuernRecipe quern -> "quern";
            case LoomMachineRecipe loom -> "loom";
            case ScrapingRecipe scrape -> "scraping";
            case StoneRecipe stone when stone.kind() == StoneRecipe.Kind.CHISEL -> "chisel";
            case GlassworkingRecipe glass -> "glassworking";
            case SewingRecipe sewing -> "sewing";
            case PotMachineRecipe pot -> "pot";
            default -> null;
        };
        if (category == null) return null;
        var page = new EmiPage(categories.get(category), holder.id().identifier(), holder);
        page.populate();
        page.measure();
        return page;
    }

    private void populate()
    {
        switch (holder.value())
        {
            case FirepitHeatingRecipe recipe -> {
                input(JeiStacks.heatingItems(recipe.ingredients()));
                var output = recipe.output();
                if (!output.item().isEmpty()) BuiltInRegistries.ITEM.getOptional(Identifier.parse(output.item())).ifPresent(item ->
                    outputs.add(EmiStack.of(JeiStacks.heat(JeiStacks.fresh(new ItemStack(item, Math.max(1, output.count()))),
                        recipe.temperature())).setChance(output.chance())));
                if (!output.fluid().isEmpty()) fluidOutput(output.fluid(), output.amount());
                notes.add(FieldGuideBook.heatTemperature(recipe.temperature(), false));
                if (outputs.isEmpty()) notes.add(Component.translatable("tfc.tooltip.food_trait.burnt_to_a_crisp"));
            }
            case AlloyRecipe recipe -> {
                for (var range : recipe.contents())
                {
                    fluid(range.fluid().toString(), 1000);
                    hints.add(Component.literal(String.format(Locale.ROOT, "%.0f–%.0f%%", range.min() * 100, range.max() * 100)));
                }
                fluidOutput(recipe.result().toString(), 1000);
            }
            case AnvilRecipe recipe -> {
                input(JeiStacks.items(recipe.ingredient()));
                requiredTier(recipe.tier());
                output(recipe.result().create());
            }
            case WeldingRecipe recipe -> {
                input(JeiStacks.items(recipe.first()));
                input(JeiStacks.items(recipe.second()));
                inputs.add(stacks("#tfc:welding_flux"));
                requiredTier(recipe.tier());
                output(recipe.result().create());
            }
            case BarrelMachineRecipe barrel -> barrel(barrel.value());
            case CastingRecipe recipe -> {
                var molds = JeiStacks.items(recipe.mold());
                catalysts.add(items(molds));
                fluid(recipe.fluid().fluid(), recipe.fluid().amount());
                results(JeiStacks.outputs(recipe.result(), molds));
            }
            case ForgeBloomRecipe bloom -> {
                input(JeiStacks.items(bloom.catalyst()));
                fluid(JeiStacks.fluids(bloom.fluid()), bloom.fluidAmount());
                output(bloom.result().create());
            }
            case BlastRecipe blast -> {
                input(JeiStacks.items(JsonParser.parseString(blast.catalyst())));
                fluid(blast.fluid().fluid(), blast.fluid().amount());
                fluidOutput(blast.result().id(), blast.result().amount());
            }
            case PotteryQuernRecipe quern -> {
                input(JeiStacks.items(quern.ingredient()));
                catalysts.add(stacks("#tfc:quern_handstones"));
                output(quern.result().stack().create());
            }
            case LoomMachineRecipe loom -> {
                var stacks = JeiStacks.items(loom.ingredient());
                input(stacks);
                results(JeiStacks.outputs(loom.result(), stacks));
            }
            case ScrapingRecipe scrape -> {
                var stacks = JeiStacks.items(scrape.ingredient());
                input(stacks);
                catalysts.add(stacks("#c:tools/knife"));
                results(JeiStacks.outputs(scrape.result(), stacks));
                scrape.extra().ifPresent(item -> results(JeiStacks.outputs(item, stacks)));
            }
            case StoneRecipe stone -> {
                input(stone.ingredient().all().map(ItemStack::new).toList());
                catalysts.add(stacks("#c:tools/chisel"));
                stone.result().ifPresent(state -> output(new ItemStack(state.getBlock())));
                stone.itemOutput().ifPresent(result -> output(JeiStacks.output(result, ItemStack.EMPTY)));
                stone.mode().ifPresent(mode -> notes.add(Component.translatable("tfc.key.cycle_chisel_mode")
                    .append(" · ").append(mode.getPath())));
            }
            case GlassworkingRecipe glass -> glass(glass);
            case SewingRecipe sewing -> sewing(sewing);
            case PotMachineRecipe pot -> pot(pot);
            default -> throw new IllegalArgumentException("Unrecognized machine " + holder.id());
        }
    }

    private void requiredTier(int value)
    {
        tier = value;
        if (tier > 0) notes.add(Component.translatable("tfc.tooltip.anvil_tier_required", Component.translatable("tfc.tooltip.tier_" + tier)));
    }

    private void barrel(BarrelRecipes.Recipe recipe)
    {
        var items = recipe.ingredient() == null ? List.<ItemStack>of() : JeiStacks.items(recipe.ingredient()).stream()
            .map(item -> item.copyWithCount(Math.max(1, recipe.inputItems()))).toList();
        input(items);
        if (recipe.fluid() != null || recipe.fluidTag() != null)
            fluid(recipe.fluid() != null ? recipe.fluid().toString() : "#" + recipe.fluidTag(), recipe.inputFluid() / JeiStacks.PER_MB);
        if (recipe.addedFluid() != null || recipe.addedTag() != null)
            fluid(recipe.addedFluid() != null ? recipe.addedFluid().toString() : "#" + recipe.addedTag(), recipe.addedAmount() / JeiStacks.PER_MB);
        if (recipe.outputFluid() != null) fluidOutput(recipe.outputFluid().toString(), recipe.outputFluidAmount() / JeiStacks.PER_MB);
        if (recipe.outputItem() != null) results(JeiStacks.outputs(recipe.outputItem(), items));
        if (recipe.onSeal() != null)
        {
            var sealed = JeiStacks.outputs(recipe.onSeal(), items);
            if (recipe.onUnseal() != null && outputs.isEmpty()) results(JeiStacks.outputs(recipe.onUnseal(), sealed));
            if (outputs.isEmpty()) results(sealed);
        }
        var player = Minecraft.getInstance().player;
        notes.add(recipe.instant() ? Component.translatable("tfc.tooltip.barrel.instant")
            : recipe.duration() <= 0 ? Component.translatable("tfc.tooltip.barrel.infinite")
            : SurvivalClient.timeDelta(recipe.duration(), player == null ? 8 : CalendarSystem.clientDate(player).map(CalendarDate::daysInMonth).orElse(8)));
    }

    private void pot(PotMachineRecipe machine)
    {
        var recipe = machine.value();
        for (var ingredient : recipe.ingredients()) input(JeiStacks.items(ingredient));
        fluid(recipe.fluid().toString(), recipe.fluidMb());
        if (machine.getSerializer() == PotMachineRecipe.SOUP)
        {
            int count = recipe.ingredients().size() / 2 + 1;
            for (var group : SurvivalNutrition.NAMES) output(JeiStacks.stack("food/" + group + "_soup").copyWithCount(count));
            variableResult = true;
        }
        else if (machine.getSerializer() == PotMachineRecipe.JAM)
        {
            BuiltInRegistries.ITEM.getOptional(Identifier.parse(recipe.sealed())).ifPresent(item -> output(new ItemStack(item, recipe.servings())));
            catalysts.add(stacks("#tfc:foods/empty_jars_with_lid"));
        }
        else
        {
            for (int i = 0; i < recipe.outputs().size(); i++)
            {
                var result = recipe.outputs().get(i);
                results(JeiStacks.outputs(result, result.dependsOnInput() && i < recipe.ingredients().size()
                    ? JeiStacks.items(recipe.ingredients().get(i)) : List.of()));
            }
            if (recipe.outputFluid() != null && !recipe.outputFluid().isEmpty()) fluidOutput(recipe.outputFluid(), recipe.outputMb());
        }
        notes.add(FieldGuideBook.heatTemperature(recipe.temperature(), false));
    }

    private void glass(GlassworkingRecipe recipe)
    {
        var batch = recipe.batch();
        input(batch.item().isEmpty() ? JeiStacks.tag(batch.tag()) : JeiStacks.items(new com.google.gson.JsonPrimitive(batch.item())));
        var result = recipe.result().create();
        String path = BuiltInRegistries.ITEM.getKey(result.getItem()).getPath();
        if (path.endsWith("poured_glass"))
            result = BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(path.equals("poured_glass")
                ? "glass_pane" : path.replace("poured_glass", "stained_glass_pane"))).map(ItemStack::new).orElse(result);
        output(result);
        for (var id : recipe.operations())
        {
            var operation = GlassOperation.byId(id);
            notes.add(Component.literal((notes.size() + 1) + ". ").append(Component.translatable("glass_operation." + id.toLanguageKey())));
            if (operation != null)
            {
                var tool = items(operation.itemIds().stream().map(BuiltInRegistries.ITEM::getOptional)
                    .flatMap(java.util.Optional::stream).map(ItemStack::new).toList());
                if (!tool.isEmpty()) catalysts.add(tool);
            }
        }
    }

    private void sewing(SewingRecipe recipe)
    {
        int light = 0, dark = 0, yarn = 0;
        for (int i = 0; i < 32; i++)
        {
            if (recipe.square(i) == 0) dark++;
            if (recipe.square(i) == 1) light++;
        }
        for (int i = 0; i < 45; i++) yarn += recipe.stitch(i);
        if (light > 0) inputs.add(stacks("#tfc:sewing_light_cloth").setAmount(Math.ceilDiv(light, 8)));
        if (dark > 0) inputs.add(stacks("#tfc:sewing_dark_cloth").setAmount(Math.ceilDiv(dark, 8)));
        if (yarn > 0) inputs.add(stacks("#c:strings").setAmount(Math.ceilDiv(yarn, 16)));
        catalysts.add(stacks("#tfc:sewing_needles"));
        output(recipe.result().create());
    }

    static EmiPage knapping(EmiRecipeCategory category, RecipeHolder<?> holder, KnappingRecipe recipe)
    {
        var page = new EmiPage(category, holder.id().identifier(), holder);
        var type = KnappingType.MANAGER.getElements().get(recipe.material());
        page.inputs.add(items(JeiStacks.items(recipe.ingredient().orElse(type.inputItem().ingredient()))).setAmount(type.inputItem().count()));
        page.output(recipe.result().create());
        page.height = 84;
        return page;
    }

    static EmiPage lamp(EmiRecipeCategory category, Identifier id, LampFuel fuel)
    {
        var page = new EmiPage(category, LFC.id("/lamp_fuel/" + id.getNamespace() + "/" + id.getPath()), null);
        page.fluid(fuel.fluid().fluids().stream().filter(f -> f.isSource(f.defaultFluidState())).toList(), 1000);
        page.catalysts.add(items(fuel.lamps().all().map(ItemStack::new).toList()));
        page.notes.add(Component.translatable("tfc.jei.lamp_fuel.burn_rate", fuel.burnRate() <= 0 ? "∞" : Float.toString(fuel.burnRate() / 20f)));
        page.measure();
        return page;
    }

    private void input(List<ItemStack> options)
    {
        var input = items(options);
        if (!input.isEmpty()) inputs.add(input);
    }

    private void fluid(String name, long mb) { fluid(JeiStacks.fluids(name), mb); }

    private void fluid(List<Fluid> options, long mb)
    {
        if (!options.isEmpty()) inputs.add(EmiIngredient.of(options.stream().map(EmiStack::of).toList(),
            Math.max(1L, mb * JeiStacks.PER_MB)));
    }

    private void fluidOutput(String name, long mb)
    {
        for (var fluid : JeiStacks.fluids(name)) outputs.add(EmiStack.of(fluid, mb * JeiStacks.PER_MB));
    }

    private void results(List<ItemStack> choices)
    {
        if (choices.isEmpty()) return;
        ItemStack first = choices.getFirst();
        if (choices.stream().allMatch(item -> ItemStack.matches(first, item))) output(first);
        else
        {
            variableResult = true;
            choices.forEach(this::output);
        }
    }

    private void output(ItemStack result)
    {
        if (!result.isEmpty()) outputs.add(EmiStack.of(JeiStacks.fresh(result.copy())));
    }

    private int rows()
    {
        return Math.max(1, Math.ceilDiv(Math.max(inputs.size() + catalysts.size(), variableResult ? 1 : outputs.size()), 3));
    }

    private void measure()
    {
        height = rows() * 20 + 6 + notes.size() * 11;
        if (holder != null && holder.value() instanceof SewingRecipe) height += 70;
        if (!hints.isEmpty()) height = 6 + 20 * hints.size();
    }

    int tier() { return tier; }

    @Override public RecipeHolder<?> getBackingRecipe() { return holder; }

    @Override public boolean supportsRecipeTree() { return !variableResult && !outputs.isEmpty(); }

    @Override
    public void addWidgets(WidgetHolder widgets)
    {
        if (holder != null && holder.value() instanceof KnappingRecipe recipe)
        {
            var type = KnappingType.MANAGER.getElements().get(recipe.material());
            var slot = widgets.addSlot(inputs.getFirst(), 0, 33);
            widgets.addDrawable(21, 2, 80, 80, (graphics, x, y, delta) -> {
                var shown = slot.getStack().getEmiStacks();
                if (!shown.isEmpty()) drawKnapping(graphics, recipe, type, shown.getFirst().getItemStack());
            });
            widgets.addTexture(EmiTexture.EMPTY_ARROW, 106, 34);
            widgets.addSlot(outputs.getFirst(), 136, 33).recipeContext(this);
            return;
        }
        int top = 3;
        if (holder != null && holder.value() instanceof SewingRecipe sewing)
        {
            widgets.addDrawable(19, 0, 116, 69, (graphics, x, y, delta) -> drawSewing(graphics, sewing));
            top += 70;
        }
        int middle = top + (hints.isEmpty() ? rows() : hints.size()) * 10 - 9;
        if (!outputs.isEmpty()) widgets.addTexture(EmiTexture.EMPTY_ARROW, 66, middle + 1);
        for (int i = 0; i < inputs.size() + catalysts.size(); i++)
        {
            boolean catalyst = i >= inputs.size();
            var input = catalyst ? catalysts.get(i - inputs.size()) : inputs.get(i);
            if (!hints.isEmpty())
            {
                widgets.addSlot(input, 0, top + i * 20);
                widgets.addText(hints.get(i), 20, top + i * 20 + 5, 0xff404040, false);
            }
            else
            {
                int count = Math.min(3, inputs.size() + catalysts.size() - 3 * (i / 3));
                int x = (outputs.isEmpty() ? 79 : 33) - 10 * count + 20 * (i % 3);
                widgets.addSlot(input, x, top + 20 * (i / 3)).catalyst(catalyst);
            }
        }
        if (variableResult && !outputs.isEmpty())
            widgets.addSlot(EmiIngredient.of(outputs), 115, middle).recipeContext(this);
        else for (int i = 0; i < outputs.size(); i++)
        {
            int count = Math.min(3, outputs.size() - 3 * (i / 3));
            widgets.addSlot(outputs.get(i), 124 - count * 10 + 20 * (i % 3),
                outputs.size() <= 3 ? middle : top + 20 * (i / 3)).recipeContext(this);
        }
        final var font = Minecraft.getInstance().font;
        for (int i = 0; i < notes.size(); i++)
        {
            Component line = notes.get(i);
            int y = top + rows() * 20 + 1 + i * 11;
            if (font.width(line) > width - 4)
            {
                widgets.addTooltipText(List.of(line), 0, y, width, 10);
                line = Component.literal(font.plainSubstrByWidth(line.getString(), width - 14) + "…");
            }
            widgets.addText(line, (width - font.width(line)) / 2, y, 0xff404040, false);
        }
    }

    private static void drawKnapping(GuiGraphicsExtractor graphics, KnappingRecipe recipe, KnappingType type, ItemStack shown)
    {
        final String base = "textures/gui/knapping/" + BuiltInRegistries.ITEM.getKey(shown.getItem()).getPath();
        final var pattern = recipe.pattern();
        final int width = pattern.getWidth(), height = pattern.getHeight();
        final int left = Math.floorDiv(5 - width, 2), top = Math.floorDiv(5 - height, 2);
        for (int i = 0; i < 25; i++)
        {
            final int x = i % 5 - left, y = i / 5 - top;
            final boolean on = x >= 0 && y >= 0 && x < width && y < height ? pattern.get(x, y) : pattern.defaultIsOn();
            if (on || type.hasOffTexture())
                graphics.blit(GuiPipeline.TEXTURED, LFC.id(base + (on ? ".png" : "_disabled.png")), i % 5 * 16, i / 5 * 16, 0, 0, 16, 16, 16, 16);
        }
    }

    private static void drawSewing(GuiGraphicsExtractor graphics, SewingRecipe recipe)
    {
        final Identifier texture = LFC.id("textures/gui/sewing.png");
        graphics.blit(GuiPipeline.TEXTURED, texture, 3, 4, 8, 14, 112, 64, 256, 256);
        for (int i = 0; i < 32; i++)
            if (recipe.square(i) >= 0) graphics.blit(GuiPipeline.TEXTURED, texture, i % 8 * 12 + 11, i / 8 * 12 + 12, 208, recipe.square(i) == 0 ? 16 : 0, 12, 12, 256, 256);
        for (int i = 0; i < 45; i++)
            if (recipe.stitch(i) != 0) graphics.blit(GuiPipeline.TEXTURED, texture, i % 9 * 12 + 9, i / 9 * 12 + 10, 192, 0, 5, 5, 256, 256);
    }
}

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
import java.util.function.Function;
import java.util.function.Predicate;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.gui.ingredient.ICraftingGridHelper;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.extensions.vanilla.crafting.ICraftingCategoryExtension;
import mezz.jei.api.recipe.types.IRecipeHolderType;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import mezz.jei.api.registration.IVanillaCategoryExtensionRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.display.SlotDisplay;

import net.dries007.tfc.fabric.util.data.KnappingType;
import net.dries007.tfc.fabric.util.data.LampFuel;

import static mezz.jei.api.recipe.RecipeIngredientRole.*;

/** Optional JEI pages, ported from the upstream integration. Only JEI loads this class. */
public final class JeiIntegration implements IModPlugin
{
    static final IRecipeHolderType<FirepitHeatingRecipe> HEATING = type("heating");
    static final IRecipeHolderType<ScrapingRecipe> SCRAPING = type("scraping");
    static final IRecipeHolderType<PotteryQuernRecipe> QUERN = type("quern");
    static final IRecipeHolderType<PotMachineRecipe> SOUP_POT = type("soup_pot"), SIMPLE_POT = type("simple_pot"), JAM_POT = type("jam_pot");
    static final IRecipeHolderType<CastingRecipe> CASTING = type("casting");
    static final IRecipeHolderType<LoomMachineRecipe> LOOM = type("loom");
    static final IRecipeHolderType<AlloyRecipe> ALLOYING = type("alloying");
    static final IRecipeHolderType<BarrelMachineRecipe> SEALED_BARREL = type("sealed_barrel"), INSTANT_BARREL = type("instant_barrel"),
        INSTANT_FLUID_BARREL = type("instant_fluid_barrel");
    static final IRecipeHolderType<ForgeBloomRecipe> BLOOMERY = type("bloomery");
    static final IRecipeHolderType<WeldingRecipe> WELDING = type("welding");
    static final IRecipeHolderType<AnvilRecipe> ANVIL = type("anvil");
    static final IRecipeHolderType<StoneRecipe> CHISEL = type("chisel");
    static final IRecipeHolderType<GlassworkingRecipe> GLASSWORKING = type("glassworking");
    static final IRecipeHolderType<BlastRecipe> BLAST_FURNACE = type("blast_furnace");
    static final IRecipeHolderType<SewingRecipe> SEWING = type("sewing");
    static final IRecipeType<LampFuel> LAMP_FUEL = IRecipeType.create(LFC.id("lamp_fuel"), LampFuel.class);
    /** Datapacks can add knapping types, so each one gets its own page. */
    private final Map<Identifier, IRecipeHolderType<KnappingRecipe>> knapping = new LinkedHashMap<>();

    private static <T extends Recipe<?>> IRecipeHolderType<T> type(String name) { return IRecipeHolderType.create(LFC.id(name)); }

    @SuppressWarnings("unchecked")
    private static <T extends Recipe<?>> List<RecipeHolder<T>> recipes(RecipeType<T> type, Predicate<T> filter)
    {
        final var level = Minecraft.getInstance().level;
        if (level == null) return List.of();
        final List<RecipeHolder<T>> result = new ArrayList<>();
        for (RecipeHolder<?> holder : level.recipeAccess().getSynchronizedRecipes().recipes())
            if (holder.value().getType() == type && filter.test((T) holder.value())) result.add((RecipeHolder<T>) holder);
        result.sort(java.util.Comparator.comparing(holder -> holder.id().identifier()));
        return result;
    }
    private static <T extends Recipe<?>> List<RecipeHolder<T>> recipes(RecipeType<T> type) { return recipes(type, recipe -> true); }

    @Override public Identifier getPluginUid() { return LFC.id("jei"); }

    /** A page for one recipe type. */
    private static <T extends Recipe<?>> JeiCategory<RecipeHolder<T>> page(IRecipeHolderType<T> type, IGuiHelper gui, int width, int height, String icon, Layout<T> layout, Paint<T> paint)
    {
        return new JeiCategory<>(type, gui, width, height, JeiStacks.stack(icon)) {
            @Override void layout(IRecipeLayoutBuilder builder, RecipeHolder<T> recipe) { layout.accept(this, builder, recipe.value()); }
            @Override void paint(RecipeHolder<T> recipe, IRecipeSlotsView slots, GuiGraphicsExtractor graphics) { paint.accept(this, recipe.value(), slots, graphics); }
        };
    }
    private interface Layout<T extends Recipe<?>> { void accept(JeiCategory<?> page, IRecipeLayoutBuilder builder, T recipe); }
    private interface Paint<T extends Recipe<?>> { void accept(JeiCategory<?> page, T recipe, IRecipeSlotsView slots, GuiGraphicsExtractor graphics); }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registry)
    {
        final IGuiHelper gui = registry.getJeiHelpers().getGuiHelper();
        registry.addRecipeCategories(
            page(HEATING, gui, 120, 38, "firepit", JeiIntegration::heating, (page, recipe, slots, graphics) -> {
                page.fire(graphics, 54, 16);
                final Component heat = FieldGuideBook.heatTemperature(recipe.temperature(), false).copy().withStyle(FieldGuideBook.heat(recipe.temperature()).getStyle());
                graphics.text(JeiCategory.font(), heat, 60 - JeiCategory.font().width(heat) / 2, 4, JeiCategory.WHITE, true);
            }),
            page(QUERN, gui, 98, 26, "quern", (page, builder, recipe) -> {
                page.items(builder, INPUT, 6, 5, JeiStacks.items(recipe.ingredient()));
                page.items(builder, CRAFTING_STATION, 26, 5, JeiStacks.tag("tfc:quern_handstones"));
                page.items(builder, OUTPUT, 76, 5, List.of(JeiStacks.fresh(recipe.result().stack().create())));
            }, (page, recipe, slots, graphics) -> page.arrow(graphics, 48, 5)),
            page(SCRAPING, gui, 98, 26, "metal/knife/black_bronze", (page, builder, recipe) -> {
                final List<ItemStack> inputs = JeiStacks.items(recipe.ingredient());
                page.items(builder, INPUT, 6, 5, inputs);
                page.items(builder, CRAFTING_STATION, 26, 5, JeiStacks.tag("c:tools/knife"));
                final var output = page.items(builder, OUTPUT, 76, 5, JeiStacks.outputs(recipe.result(), inputs));
                recipe.extra().ifPresent(extra -> output.addItemStacks(JeiStacks.outputs(extra, inputs)));
            }, (page, recipe, slots, graphics) -> page.arrow(graphics, 48, 5)),
            page(SOUP_POT, gui, 175, 50, "pot", (page, builder, recipe) -> {
                potInputs(page, builder, recipe);
                final int servings = Math.max(1, recipe.value().ingredients().size() / 2 + 1);
                page.items(builder, OUTPUT, 126, 6, java.util.stream.Stream.of("dairy", "fruit", "grain", "protein", "vegetables")
                    .map(name -> JeiStacks.fresh(JeiStacks.stack("food/" + name + "_soup").copyWithCount(servings))).toList());
            }, JeiIntegration::potPaint),
            page(SIMPLE_POT, gui, 110, 100, "pot", JeiIntegration::simplePot, (page, recipe, slots, graphics) -> page.fire(graphics, 47, 45)),
            page(JAM_POT, gui, 175, 50, "pot", (page, builder, recipe) -> {
                potInputs(page, builder, recipe);
                final ItemStack jar = BuiltInRegistries.ITEM.getOptional(Identifier.parse(recipe.value().sealed())).map(ItemStack::new).orElse(ItemStack.EMPTY);
                page.items(builder, OUTPUT, 126, 6, List.of(JeiStacks.fresh(jar.copyWithCount(Math.max(1, recipe.value().servings())))));
            }, JeiIntegration::potPaint),
            page(CASTING, gui, 98, 26, "ceramic/ingot_mold", (page, builder, recipe) -> {
                final var fluids = JeiStacks.fluids(recipe.fluid().fluid());
                final List<ItemStack> molds = new ArrayList<>();
                for (ItemStack mold : JeiStacks.items(recipe.mold()))
                    for (var fluid : fluids)
                    {
                        final ItemStack filled = JeiStacks.fill(mold, fluid, recipe.fluid().amount() * JeiStacks.PER_MB);
                        molds.add(filled.isEmpty() ? mold : filled);
                    }
                page.items(builder, INPUT, 6, 5, molds);
                page.fluids(builder, INPUT, 26, 5, fluids, recipe.fluid().amount());
                page.items(builder, OUTPUT, 76, 5, List.of(recipe.result().create()));
            }, (page, recipe, slots, graphics) -> page.arrow(graphics, 48, 5)),
            page(LOOM, gui, 78, 26, "burlap_cloth", (page, builder, recipe) -> {
                final List<ItemStack> inputs = JeiStacks.items(recipe.ingredient());
                page.items(builder, INPUT, 6, 5, inputs);
                page.items(builder, OUTPUT, 56, 5, JeiStacks.outputs(recipe.result(), inputs));
            }, (page, recipe, slots, graphics) -> page.arrow(graphics, 28, 5)),
            page(ALLOYING, gui, 170, 82, "crucible", JeiIntegration::alloy, JeiIntegration::alloyPaint),
            page(SEALED_BARREL, gui, 148, 32, "wood/barrel/maple", JeiIntegration::barrel, (page, recipe, slots, graphics) -> {
                final BarrelRecipes.Recipe value = recipe.value();
                page.arrow(graphics, value.onSeal() == null ? 63 : 48, 5);
                if (value.onSeal() != null) page.arrow(graphics, 98, 5);
                final var player = Minecraft.getInstance().player;
                final Component time = value.duration() <= 0 ? Component.translatable("tfc.tooltip.while_sealed")
                    : SurvivalClient.timeDelta(value.duration(), player == null ? 8 : CalendarSystem.clientDate(player).map(CalendarDate::daysInMonth).orElse(8));
                graphics.text(JeiCategory.font(), time, 74 - JeiCategory.font().width(time) / 2, 24, JeiCategory.BLACK, false);
            }),
            page(INSTANT_BARREL, gui, 118, 26, "wood/barrel/douglas_fir", JeiIntegration::barrel, (page, recipe, slots, graphics) -> page.arrow(graphics, 48, 5)),
            page(INSTANT_FLUID_BARREL, gui, 118, 26, "wood/barrel/kapok", JeiIntegration::barrel, (page, recipe, slots, graphics) -> page.arrow(graphics, 48, 5)),
            page(BLOOMERY, gui, 98, 26, "bloomery", (page, builder, recipe) -> {
                page.items(builder, INPUT, 6, 5, JeiStacks.items(recipe.catalyst()));
                page.fluids(builder, INPUT, 26, 5, JeiStacks.fluids(recipe.fluid()), recipe.fluidAmount());
                page.items(builder, OUTPUT, 76, 5, List.of(recipe.result().create()));
            }, (page, recipe, slots, graphics) -> page.arrow(graphics, 48, 5)),
            page(WELDING, gui, 118, 26, "metal/hammer/wrought_iron", (page, builder, recipe) -> {
                page.items(builder, INPUT, 6, 5, JeiStacks.items(recipe.first()));
                page.items(builder, INPUT, 26, 5, JeiStacks.items(recipe.second()));
                page.items(builder, INPUT, 46, 5, JeiStacks.tag("tfc:welding_flux"));
                tier(page.items(builder, OUTPUT, 96, 5, List.of(recipe.result().create())), recipe.tier());
            }, (page, recipe, slots, graphics) -> page.arrow(graphics, 68, 5)),
            page(ANVIL, gui, 98, 26, "metal/anvil/bronze", (page, builder, recipe) -> {
                page.items(builder, INPUT, 6, 5, JeiStacks.items(recipe.ingredient()));
                tier(page.items(builder, OUTPUT, 76, 5, List.of(recipe.result().create())), recipe.tier());
            }, (page, recipe, slots, graphics) -> page.arrow(graphics, 36, 5)),
            page(CHISEL, gui, 118, 26, "metal/chisel/black_bronze", JeiIntegration::chisel, JeiIntegration::chiselPaint),
            page(GLASSWORKING, gui, 175, 110, "blowpipe_with_glass", JeiIntegration::glass, JeiIntegration::glassPaint),
            page(BLAST_FURNACE, gui, 98, 26, "blast_furnace", (page, builder, recipe) -> {
                page.items(builder, INPUT, 6, 5, JeiStacks.items(JsonParser.parseString(recipe.catalyst())));
                page.fluids(builder, INPUT, 26, 5, JeiStacks.fluids(recipe.fluid().fluid()), recipe.fluid().amount());
                page.fluids(builder, OUTPUT, 76, 5, JeiStacks.fluids(recipe.result().id()), recipe.result().amount());
            }, (page, recipe, slots, graphics) -> page.arrow(graphics, 48, 5)),
            page(SEWING, gui, 144, 70, "bone_needle", (page, builder, recipe) -> page.items(builder, OUTPUT, 120, 25, List.of(recipe.result().create())), JeiIntegration::sewingPaint),
            new LampPage(gui)
        );
        knapping.clear();
        for (var entry : KnappingType.MANAGER.getElements().entrySet())
        {
            final IRecipeHolderType<KnappingRecipe> type = type(entry.getKey().getPath() + "_knapping");
            knapping.put(entry.getKey(), type);
            registry.addRecipeCategories(new KnappingPage(type, gui, entry.getValue()));
        }
    }

    private static void tier(IRecipeSlotBuilder slot, int tier)
    {
        if (tier > 0) slot.addRichTooltipCallback((view, tooltip) -> tooltip.add(Component.translatable("tfc.tooltip.anvil_tier_required", Component.translatable("tfc.tooltip.tier_" + tier))));
    }

    private static void heating(JeiCategory<?> page, IRecipeLayoutBuilder builder, FirepitHeatingRecipe recipe)
    {
        final List<ItemStack> inputs = JeiStacks.heatingItems(recipe.ingredients());
        page.items(builder, INPUT, 21, 17, inputs.stream().map(stack -> JeiStacks.heat(stack.copy(), recipe.temperature())).toList());
        final IRecipeSlotBuilder output = page.slot(builder, OUTPUT, 85, 17);
        final FirepitHeatingRecipe.Output result = recipe.output();
        if (!result.item().isEmpty())
            BuiltInRegistries.ITEM.getOptional(Identifier.parse(result.item())).ifPresent(item ->
                output.add(JeiStacks.heat(JeiStacks.fresh(new ItemStack(item, Math.max(1, result.count()))), recipe.temperature())));
        if (!result.fluid().isEmpty()) JeiCategory.addFluids(output, JeiStacks.fluids(result.fluid()), result.amount());
    }

    private static void potInputs(JeiCategory<?> page, IRecipeLayoutBuilder builder, PotMachineRecipe recipe)
    {
        int i = 0;
        for (JsonElement ingredient : recipe.value().ingredients()) page.items(builder, INPUT, 6 + 20 * i++, 6, JeiStacks.items(ingredient));
        page.fluids(builder, INPUT, 46, 26, JeiStacks.fluids(recipe.value().fluid().toString()), recipe.value().fluidMb());
    }
    private static void potPaint(JeiCategory<?> page, PotMachineRecipe recipe, IRecipeSlotsView slots, GuiGraphicsExtractor graphics)
    {
        page.fire(graphics, 27, 25);
        page.arrow(graphics, 103, 26);
    }
    private static void simplePot(JeiCategory<?> page, IRecipeLayoutBuilder builder, PotMachineRecipe recipe)
    {
        final int[] x = {5, -5, 15, -5, 15}, y = {5, 25, 25, 45, 45};
        final FirepitPotRecipes.Recipe value = recipe.value();
        for (int i = 0; i < value.ingredients().size(); i++) page.items(builder, INPUT, 11 + x[i], 1 + y[i], JeiStacks.items(value.ingredients().get(i)));
        page.fluids(builder, INPUT, 16, 66, JeiStacks.fluids(value.fluid().toString()), value.fluidMb());
        for (int i = 0; i < value.outputs().size(); i++)
        {
            final RecipeOutput output = value.outputs().get(i);
            final List<ItemStack> stacks = JeiStacks.outputs(output, output.dependsOnInput() && i < value.ingredients().size() ? JeiStacks.items(value.ingredients().get(i)) : List.of());
            if (!stacks.isEmpty()) page.items(builder, OUTPUT, 71 + x[i], 1 + y[i], stacks);
        }
        if (value.outputFluid() != null && !value.outputFluid().isEmpty())
            page.fluids(builder, OUTPUT, 76, 66, JeiStacks.fluids(value.outputFluid()), value.outputMb());
    }

    private static int alloyY(int count, int index)
    {
        final int rows = (count + 1) / 2;
        return (82 - (18 * rows + 2 * (rows - 1))) / 2 + index / 2 * 20;
    }
    private static void alloy(JeiCategory<?> page, IRecipeLayoutBuilder builder, AlloyRecipe recipe)
    {
        final int count = recipe.contents().size();
        for (int i = 0; i < count; i++)
            page.fluids(builder, INPUT, (i % 2 == 0 ? 4 : 70) + 1, alloyY(count, i) + 1, JeiStacks.fluids(recipe.contents().get(i).fluid().toString()), 1000);
        page.fluids(builder, OUTPUT, 149, 33, JeiStacks.fluids(recipe.result().toString()), 1000);
    }
    private static void alloyPaint(JeiCategory<?> page, AlloyRecipe recipe, IRecipeSlotsView slots, GuiGraphicsExtractor graphics)
    {
        final int count = recipe.contents().size();
        for (int i = 0; i < count; i++)
        {
            final AlloyRecipe.Range range = recipe.contents().get(i);
            final String text = Math.abs(range.max() - range.min()) < 1e-6 ? String.format(java.util.Locale.ROOT, "%.0f%%", range.max() * 100)
                : String.format(java.util.Locale.ROOT, "%.0f-%.0f%%", range.min() * 100, range.max() * 100);
            graphics.text(JeiCategory.font(), text, (i % 2 == 0 ? 4 : 70) + 20, alloyY(count, i) + 9 - JeiCategory.font().lineHeight / 2, JeiCategory.BLACK, false);
        }
        page.fire(graphics, 130, 34);
    }

    private static void barrel(JeiCategory<?> page, IRecipeLayoutBuilder builder, BarrelMachineRecipe recipe)
    {
        final BarrelRecipes.Recipe value = recipe.value();
        final boolean sealed = recipe.getType() == BarrelMachineRecipe.SEALED_TYPE;
        final int[] x = !sealed ? new int[] {6, 26, 76, 96} : value.onSeal() != null ? new int[] {6, 26, 125, 96} : new int[] {21, 41, 91, 111};
        final List<ItemStack> inputs = value.ingredient() == null ? List.of()
            : JeiStacks.items(value.ingredient()).stream().map(stack -> stack.copyWithCount(Math.max(1, value.inputItems()))).toList();
        final var inputFluids = value.fluid() != null ? JeiStacks.fluids(value.fluid().toString()) : value.fluidTag() != null ? JeiStacks.fluids("#" + value.fluidTag()) : List.<net.minecraft.world.level.material.Fluid>of();
        if (!inputFluids.isEmpty()) page.fluids(builder, INPUT, inputs.isEmpty() ? x[1] : x[0], 5, inputFluids, value.inputFluid() / JeiStacks.PER_MB);
        if (value.addedFluid() != null || value.addedTag() != null)
            page.fluids(builder, INPUT, x[0], 5, JeiStacks.fluids(value.addedFluid() != null ? value.addedFluid().toString() : "#" + value.addedTag()), value.addedAmount() / JeiStacks.PER_MB);
        final IRecipeSlotBuilder input = inputs.isEmpty() ? null : page.items(builder, INPUT, x[1], 5, inputs);
        final boolean hasFluid = value.outputFluid() != null;
        if (hasFluid) page.fluids(builder, OUTPUT, x[2], 5, JeiStacks.fluids(value.outputFluid().toString()), value.outputFluidAmount() / JeiStacks.PER_MB);

        List<ItemStack> outputs = value.outputItem() == null ? List.of() : JeiStacks.outputs(value.outputItem(), inputs);
        IRecipeSlotBuilder middle = null;
        if (value.onSeal() != null)
        {
            // Sealing and unsealing apply and reverse one change, so only the sealed state needs its own slot.
            final List<ItemStack> held = JeiStacks.outputs(value.onSeal(), inputs);
            middle = page.items(builder, RENDER_ONLY, 76, 5, held).addRichTooltipCallback((view, tooltip) -> tooltip.add(Component.translatable("tfc.tooltip.while_sealed_description")
                .withStyle(net.minecraft.ChatFormatting.DARK_PURPLE, net.minecraft.ChatFormatting.ITALIC)));
            if (outputs.isEmpty() && value.onUnseal() != null) outputs = JeiStacks.outputs(value.onUnseal(), held);
        }
        if (outputs.isEmpty()) return;
        final IRecipeSlotBuilder output = page.items(builder, OUTPUT, hasFluid ? x[3] : x[2], 5, outputs);
        final boolean linked = value.outputItem() != null && value.outputItem().dependsOnInput() || value.onSeal() != null && value.onSeal().dependsOnInput();
        if (input == null || !linked || outputs.size() != inputs.size()) return;
        if (middle == null) builder.createFocusLink(input, output); else builder.createFocusLink(middle, input, output);
    }

    private static void chisel(JeiCategory<?> page, IRecipeLayoutBuilder builder, StoneRecipe recipe)
    {
        page.items(builder, INPUT, 6, 5, recipe.ingredient().all().map(ItemStack::new).filter(stack -> !stack.isEmpty()).toList());
        page.items(builder, INPUT, 26, 5, JeiStacks.tag("c:tools/chisel"));
        final IRecipeSlotBuilder output = page.slot(builder, OUTPUT, 76, 5);
        recipe.result().map(state -> new ItemStack(state.getBlock())).filter(stack -> !stack.isEmpty()).ifPresent(output::add);
        final IRecipeSlotBuilder extra = page.slot(builder, OUTPUT, 96, 5);
        recipe.itemOutput().map(value -> JeiStacks.output(value, ItemStack.EMPTY)).filter(stack -> !stack.isEmpty()).ifPresent(extra::add);
    }
    private static void chiselPaint(JeiCategory<?> page, StoneRecipe recipe, IRecipeSlotsView slots, GuiGraphicsExtractor graphics)
    {
        final int u = switch (recipe.mode().map(Identifier::toString).orElse("")) { case "tfc:smooth" -> 0; case "tfc:stair" -> 20; case "tfc:slab" -> 40; default -> -1; };
        if (u >= 0) graphics.blit(GuiPipeline.TEXTURED, LFC.id("textures/gui/icons/overlay.png"), 48, 3, u, 58, 20, 20, 256, 256);
        else page.arrow(graphics, 48, 5);
    }

    private static void glass(JeiCategory<?> page, IRecipeLayoutBuilder builder, GlassworkingRecipe recipe)
    {
        final GlassworkingRecipe.Batch batch = recipe.batch();
        page.items(builder, INPUT, 6, 5, batch.item().isEmpty() ? JeiStacks.tag(batch.tag()) : JeiStacks.items(new com.google.gson.JsonPrimitive(batch.item())));
        ItemStack result = recipe.result().create();
        final String name = BuiltInRegistries.ITEM.getKey(result.getItem()).getPath();
        // Poured glass is broken into panes, which are what a player wants to look up.
        if (name.endsWith("poured_glass"))
            result = BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(name.equals("poured_glass") ? "glass_pane" : name.replace("poured_glass", "stained_glass_pane")))
                .map(ItemStack::new).orElse(result);
        page.items(builder, OUTPUT, 120, 5, List.of(result));
        for (int i = 0; i < recipe.operations().size(); i++)
            page.items(builder, CRAFTING_STATION, i < 3 ? 6 : 90, 25 * (i % 3 + 1), glassTools(recipe.operations().get(i)));
    }
    private static List<ItemStack> glassTools(Identifier operation)
    {
        return switch (operation.getPath())
        {
            case "blow", "stretch", "table_pour", "basin_pour" -> List.of(JeiStacks.stack("blowpipe_with_glass"), JeiStacks.stack("ceramic_blowpipe_with_glass"));
            case "roll" -> List.of(JeiStacks.stack("wool_cloth"));
            case "pinch" -> List.of(JeiStacks.stack("jacks"));
            case "flatten" -> List.of(JeiStacks.stack("paddle"));
            case "saw" -> List.of(JeiStacks.stack("gem_saw"));
            default -> GlassPowder.items(operation);
        };
    }
    private static void glassPaint(JeiCategory<?> page, GlassworkingRecipe recipe, IRecipeSlotsView slots, GuiGraphicsExtractor graphics)
    {
        page.arrow(graphics, 92, 5);
        final int count = recipe.operations().size();
        for (int i = 0; i < count; i++)
        {
            final Component text = Component.literal(i + 1 + ". ").append(Component.translatable("glass_operation." + recipe.operations().get(i).toLanguageKey()));
            int y = 25 * (i % 3 + 1) + 5;
            final int width = i + 3 < count ? i < 3 ? 55 : 75 : 200;
            for (var line : JeiCategory.font().split(text, width))
            {
                graphics.text(JeiCategory.font(), line, (i < 3 ? 6 : 90) + 20, y, JeiCategory.BLACK, false);
                y += JeiCategory.font().lineHeight;
            }
        }
    }

    private static void sewingPaint(JeiCategory<?> page, SewingRecipe recipe, IRecipeSlotsView slots, GuiGraphicsExtractor graphics)
    {
        final Identifier texture = LFC.id("textures/gui/sewing.png");
        graphics.blit(GuiPipeline.TEXTURED, texture, 3, 4, 8, 14, 112, 64, 256, 256);
        for (int i = 0; i < 32; i++)
            if (recipe.square(i) >= 0) graphics.blit(GuiPipeline.TEXTURED, texture, i % 8 * 12 + 11, i / 8 * 12 + 12, 208, recipe.square(i) == 0 ? 16 : 0, 12, 12, 256, 256);
        for (int i = 0; i < 45; i++)
            if (recipe.stitch(i) != 0) graphics.blit(GuiPipeline.TEXTURED, texture, i % 9 * 12 + 9, i / 9 * 12 + 10, 192, 0, 5, 5, 256, 256);
    }

    private static final class KnappingPage extends JeiCategory<RecipeHolder<KnappingRecipe>>
    {
        private final KnappingType type;
        KnappingPage(IRecipeHolderType<KnappingRecipe> recipeType, IGuiHelper gui, KnappingType type)
        {
            super(recipeType, gui, 155, 82, type.icon().create());
            this.type = type;
        }
        @Override void layout(IRecipeLayoutBuilder builder, RecipeHolder<KnappingRecipe> holder)
        {
            final KnappingRecipe recipe = holder.value();
            final int count = type.inputItem().count();
            final Ingredient ingredient = recipe.ingredient().orElse(type.inputItem().ingredient());
            items(builder, INPUT, 0, 33, JeiStacks.items(ingredient).stream().map(stack -> stack.copyWithCount(count)).toList()).setSlotName("input");
            items(builder, OUTPUT, 137, 33, List.of(recipe.result().create()));
        }
        @Override void paint(RecipeHolder<KnappingRecipe> holder, IRecipeSlotsView slots, GuiGraphicsExtractor graphics)
        {
            arrow(graphics, 106, 33);
            final ItemStack shown = slots.findSlotByName("input").flatMap(view -> view.getDisplayedItemStack()).orElse(ItemStack.EMPTY);
            if (shown.isEmpty()) return;
            final String base = "textures/gui/knapping/" + BuiltInRegistries.ITEM.getKey(shown.getItem()).getPath();
            final var pattern = holder.value().pattern();
            final int width = pattern.getWidth(), height = pattern.getHeight();
            final int left = Math.floorDiv(5 - width, 2), top = Math.floorDiv(5 - height, 2);
            for (int i = 0; i < 25; i++)
            {
                final int x = i % 5 - left, y = i / 5 - top;
                final boolean on = x >= 0 && y >= 0 && x < width && y < height ? pattern.get(x, y) : pattern.defaultIsOn();
                if (on || type.hasOffTexture())
                    graphics.blit(GuiPipeline.TEXTURED, LFC.id(base + (on ? ".png" : "_disabled.png")), 21 + i % 5 * 16, 1 + i / 5 * 16, 0, 0, 16, 16, 16, 16);
            }
        }
    }

    private static final class LampPage extends JeiCategory<LampFuel>
    {
        LampPage(IGuiHelper gui) { super(LAMP_FUEL, gui, 140, 38, JeiStacks.stack("metal/lamp/blue_steel")); }
        private static Component rate(LampFuel fuel)
        {
            final int seconds = fuel.burnRate() / 20;
            return Component.translatable("tfc.jei.lamp_fuel.burn_rate", seconds <= 0 ? "\u221e" : String.valueOf(seconds));
        }
        @Override void layout(IRecipeLayoutBuilder builder, LampFuel fuel)
        {
            fluids(builder, INPUT, 3, 11, fuel.fluid().fluids().stream().filter(fluid -> fluid.isSource(fluid.defaultFluidState())).toList(), 1000);
            items(builder, CRAFTING_STATION, 43, 11, fuel.lamps().all().map(ItemStack::new).filter(stack -> !stack.isEmpty()).toList());
        }
        @Override void paint(LampFuel fuel, IRecipeSlotsView slots, GuiGraphicsExtractor graphics)
        {
            graphics.blit(GuiPipeline.TEXTURED, ICONS, 22, 11, 0, 48, 20, 20, 256, 256);
            int height = 20;
            if (fuel.burnRate() > 0)
            {
                final long period = fuel.burnRate() * 5L;
                height = 20 - (int) (20 * (System.currentTimeMillis() % period / (float) period));
            }
            if (height > 0) graphics.blit(GuiPipeline.TEXTURED, ICONS, 22, 31 - height, 20, 68 - height, 20, height, 256, 256);
            graphics.text(font(), rate(fuel), 65, 15, WHITE, true);
        }
        @Override public void getTooltip(ITooltipBuilder tooltip, LampFuel fuel, IRecipeSlotsView slots, double mouseX, double mouseY)
        {
            final long capacity = MetalLampData.CAPACITY / MetalLampData.PER_MB, days = fuel.burnRate() * capacity / 24000;
            if (mouseX >= 65 && mouseX < 65 + font().width(rate(fuel)) && mouseY >= 15 && mouseY < 15 + font().lineHeight)
                tooltip.add(Component.translatable("tfc.jei.lamp_fuel.days", days <= 0 ? "\u221e" : String.valueOf(days), capacity));
        }
    }

    @Override
    public void registerRecipes(IRecipeRegistration registry)
    {
        registry.addRecipes(HEATING, recipes(FirepitHeatingRecipe.TYPE));
        registry.addRecipes(SCRAPING, recipes(ScrapingRecipe.TYPE));
        registry.addRecipes(QUERN, recipes(PotteryQuernRecipe.TYPE));
        registry.addRecipes(SOUP_POT, recipes(PotMachineRecipe.TYPE, recipe -> recipe.getSerializer() == PotMachineRecipe.SOUP));
        registry.addRecipes(SIMPLE_POT, recipes(PotMachineRecipe.TYPE, recipe -> recipe.getSerializer() == PotMachineRecipe.SIMPLE));
        registry.addRecipes(JAM_POT, recipes(PotMachineRecipe.TYPE, recipe -> recipe.getSerializer() == PotMachineRecipe.JAM));
        registry.addRecipes(CASTING, recipes(CastingRecipe.TYPE));
        registry.addRecipes(LOOM, recipes(LoomMachineRecipe.TYPE));
        registry.addRecipes(ALLOYING, recipes(AlloyRecipe.TYPE));
        registry.addRecipes(SEALED_BARREL, recipes(BarrelMachineRecipe.SEALED_TYPE));
        // Cooling any hot item is not a useful entry, so upstream leaves it out as well.
        registry.addRecipes(INSTANT_BARREL, recipes(BarrelMachineRecipe.INSTANT_TYPE, recipe -> recipe.value().ingredient() == null || !JeiStacks.items(recipe.value().ingredient()).isEmpty()));
        registry.addRecipes(INSTANT_FLUID_BARREL, recipes(BarrelMachineRecipe.FLUID_TYPE));
        registry.addRecipes(BLOOMERY, recipes(ForgeBloomRecipe.TYPE));
        registry.addRecipes(WELDING, recipes(WeldingRecipe.TYPE));
        registry.addRecipes(ANVIL, recipes(AnvilRecipe.TYPE));
        registry.addRecipes(CHISEL, recipes(StoneRecipe.Kind.CHISEL.type));
        registry.addRecipes(GLASSWORKING, recipes(GlassworkingRecipe.TYPE));
        registry.addRecipes(BLAST_FURNACE, recipes(BlastRecipe.TYPE));
        registry.addRecipes(SEWING, recipes(SewingRecipe.TYPE));
        registry.addRecipes(LAMP_FUEL, List.copyOf(LampFuel.MANAGER.getValues()));
        knapping.forEach((id, type) -> registry.addRecipes(type, recipes(KnappingRecipe.TYPE, recipe -> recipe.material().equals(id))));
        registry.addRecipes(RecipeTypes.CRAFTING, JeiDisplayRecipe.all());
    }

    private static void station(IRecipeCatalystRegistration registry, IRecipeType<?> type, String... names)
    {
        for (String name : names)
        {
            final List<ItemStack> stacks = name.startsWith("#") ? JeiStacks.tag(name.substring(1)) : List.of(JeiStacks.stack(name));
            for (ItemStack stack : stacks) if (!stack.isEmpty()) registry.addCraftingStation(type, stack);
        }
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registry)
    {
        station(registry, HEATING, "firepit");
        station(registry, QUERN, "quern", "#tfc:quern_handstones");
        station(registry, SIMPLE_POT, "pot");
        station(registry, SOUP_POT, "pot", "ceramic/bowl");
        registry.addCraftingStation(SOUP_POT, Items.BOWL);
        station(registry, JAM_POT, "pot", "#tfc:foods/empty_jars_with_lid");
        station(registry, ALLOYING, "crucible", "ceramic/vessel", "#tfc:colored_vessels");
        station(registry, BLOOMERY, "bloomery");
        station(registry, BLAST_FURNACE, "blast_furnace", "#tfc:blast_furnace_tuyeres");
        station(registry, SEWING, "#tfc:sewing_needles", "#tfc:sewing_dark_cloth", "#tfc:sewing_light_cloth", "#tfc:sewing_tables");
        station(registry, GLASSWORKING, "#tfc:all_blowpipes");
        station(registry, SCRAPING, "#c:tools/knife");
        station(registry, WELDING, "#tfc:anvils");
        station(registry, ANVIL, "#tfc:anvils");
        station(registry, LOOM, "#tfc:looms", "power_loom");
        for (var type : List.of(SEALED_BARREL, INSTANT_BARREL, INSTANT_FLUID_BARREL)) station(registry, type, "#tfc:barrels");
        station(registry, LAMP_FUEL, "#tfc:lamps");
        registry.addCraftingStation(RecipeTypes.CRAFTING, JeiStacks.tag("tfc:workbenches").toArray(ItemStack[]::new));
        knapping.forEach((id, type) -> {
            final KnappingType value = KnappingType.MANAGER.getElements().get(id);
            if (value != null) registry.addCraftingStation(type, JeiStacks.items(value.inputItem().ingredient()).toArray(ItemStack[]::new));
        });
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registry)
    {
        registry.addRecipeClickArea(KnappingClient.class, 97, 44, 22, 15, knapping.values().toArray(IRecipeType[]::new));
        registry.addRecipeClickArea(AnvilClient.class, 141, 40, 9, 14, ANVIL, WELDING);
        registry.addRecipeClickArea(BarrelClient.class, 92, 21, 9, 14, SEALED_BARREL, INSTANT_BARREL, INSTANT_FLUID_BARREL);
        registry.addRecipeClickArea(CrucibleClient.class, 82, 100, 10, 15, HEATING);
        registry.addRecipeClickArea(CrucibleClient.class, 139, 100, 10, 15, ALLOYING, CASTING);
        registry.addRecipeClickArea(FirepitClient.class, 79, 46, 18, 10, HEATING);
        registry.addRecipeClickArea(FirepitGrillClient.class, 61, 37, 18, 10, HEATING);
        registry.addRecipeClickArea(FirepitPotClient.class, 77, 6, 9, 14, SIMPLE_POT, SOUP_POT, JAM_POT);
        registry.addRecipeClickArea(SewingClient.class, 125, 84, 22, 15, SEWING);
        // Keep the item list clear of the inventory tabs.
        registry.addGuiContainerHandler(InventoryScreen.class, new Tabs<>(false));
        registry.addGuiContainerHandler(CreativeModeInventoryScreen.class, new Tabs<>(true));
        registry.addGuiContainerHandler(SurvivalInfoScreen.class, new Tabs<>(false));
    }

    private record Tabs<T extends AbstractContainerScreen<?>>(boolean creative) implements IGuiContainerHandler<T>
    {
        @Override public List<Rect2i> getGuiExtraAreas(T screen)
        {
            final List<Rect2i> areas = new ArrayList<>();
            final var position = (net.dries007.tfc.fabric.mixin.SurvivalContainerPositionAccessor) screen;
            for (SurvivalInventoryTabs.Tab tab : SurvivalInventoryTabs.Tab.values())
                if (tab != SurvivalInventoryTabs.Tab.BOOK || SurvivalHudConfig.guideTab)
                    areas.add(new Rect2i(position.lfc$left() + 176, position.lfc$top() + 4 + tab.ordinal() * 23, 22, 22));
            return areas;
        }
    }

    @Override public void registerRecipeTransferHandlers(IRecipeTransferRegistration registry) { JeiTransfers.register(registry); }

    @Override
    public void registerVanillaCategoryExtensions(IVanillaCategoryExtensionRegistration registry)
    {
        final var crafting = registry.getCraftingCategory();
        crafting.addExtension(AdvancedShapelessRecipe.class, new Extension<AdvancedShapelessRecipe>(recipe -> {
            final List<List<ItemStack>> inputs = inputs(recipe.ingredients.stream().map(java.util.Optional::of).toList(), recipe.conditions);
            int primary = -1;
            for (int i = 0; recipe.primary.isPresent() && primary < 0 && i < inputs.size(); i++)
                if (recipe.ingredients.get(i).equals(recipe.primary.get()) || inputs.get(i).stream().anyMatch(stack -> recipe.primary.get().test(stack))) primary = i;
            return Grid.of(inputs, 0, 0, primary, recipe.result, recipe.remainder);
        }));
        crafting.addExtension(AdvancedShapedRecipe.class, new Extension<AdvancedShapedRecipe>(recipe -> Grid.of(inputs(recipe.shape.ingredients(), recipe.conditions),
            recipe.shape.width(), recipe.shape.height(), recipe.inputRow * recipe.shape.width() + recipe.inputColumn, recipe.result, recipe.remainder)));
        crafting.addExtension(JeiDisplayRecipe.class, new Extension<JeiDisplayRecipe>(recipe -> new Grid(recipe.inputs, 0, 0, recipe.outputs.size() > 1 ? 1 : -1, recipe.outputs, List.of())));
    }

    private static List<List<ItemStack>> inputs(List<java.util.Optional<Ingredient>> ingredients, List<RecipeCondition> conditions)
    {
        final List<List<ItemStack>> inputs = new ArrayList<>();
        for (var ingredient : ingredients) inputs.add(ingredient.map(JeiStacks::items).orElse(List.of()));
        for (RecipeCondition condition : conditions) inputs.set(condition.index(), JeiStacks.constrain(condition.ingredient(), inputs.get(condition.index())));
        return inputs;
    }

    record Grid(List<List<ItemStack>> inputs, int width, int height, int primary, List<ItemStack> outputs, List<ItemStack> extra)
    {
        static Grid of(List<List<ItemStack>> inputs, int width, int height, int primary, RecipeOutput result, java.util.Optional<RecipeOutput> remainder)
        {
            final boolean valid = primary >= 0 && primary < inputs.size();
            final List<ItemStack> outputs = JeiStacks.outputs(result, valid && !result.modifiers().isEmpty() ? inputs.get(primary) : List.of());
            final List<ItemStack> extra = remainder.stream().flatMap(value -> value.modifiers().stream()).flatMap(modifier -> modifier.extra().stream()).map(template -> template.create()).toList();
            return new Grid(inputs, width, height, valid && result.dependsOnInput() ? primary : -1, outputs, extra);
        }
    }

    /** Lays out crafting whose inputs or result carry item data that plain ingredients cannot show. */
    private record Extension<R extends CraftingRecipe>(Function<R, Grid> grid) implements ICraftingCategoryExtension<R>
    {
        @Override public List<SlotDisplay> getIngredients(RecipeHolder<R> recipe)
        {
            return grid.apply(recipe.value()).inputs.stream().<SlotDisplay>map(stacks -> new SlotDisplay.Composite(stacks.stream()
                .<SlotDisplay>map(stack -> new SlotDisplay.ItemSlotDisplay(stack.getItem())).toList())).toList();
        }
        @Override public int getWidth(RecipeHolder<R> recipe) { return grid.apply(recipe.value()).width; }
        @Override public int getHeight(RecipeHolder<R> recipe) { return grid.apply(recipe.value()).height; }
        @Override public void setRecipe(RecipeHolder<R> recipe, IRecipeLayoutBuilder builder, ICraftingGridHelper helper, IFocusGroup focuses)
        {
            final Grid value = grid.apply(recipe.value());
            final List<IRecipeSlotBuilder> slots = helper.createAndSetInputs(builder, value.inputs, value.width, value.height);
            if (value.width == 0) builder.setShapeless();
            final IRecipeSlotBuilder output = helper.createAndSetOutputs(builder, value.outputs);
            if (value.primary >= 0 && value.outputs.size() == value.inputs.get(value.primary).size())
            {
                final int count = value.inputs.size(), size = count == 1 ? 1 : count <= 4 ? 2 : 3;
                builder.createFocusLink(slots.get(helper.getCraftingIndex(value.primary, value.width == 0 ? size : value.width, value.width == 0 ? size : value.height)), output);
            }
            if (!value.extra.isEmpty()) builder.addOutputSlot(60, 0).addItemStacks(value.extra);
        }
    }
}

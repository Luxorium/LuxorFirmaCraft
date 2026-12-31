/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.drawable.IDrawableAnimated;
import mezz.jei.api.gui.drawable.IDrawableStatic;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;

/** Shared drawing for the TFC pages, using the upstream layouts and textures. */
abstract class JeiCategory<T> extends AbstractRecipeCategory<T>
{
    static final Identifier ICONS = LFC.id("textures/gui/jei/icons.png");
    static final int BLACK = 0xff000000, WHITE = 0xffffffff;

    protected final IDrawableStatic slot, fire, arrow;
    protected final IDrawableAnimated fireAnimated, arrowAnimated;

    JeiCategory(IRecipeType<T> type, IGuiHelper gui, int width, int height, ItemStack icon)
    {
        super(type, Component.translatable("tfc.jei." + type.getUid().getPath()), gui.createDrawableItemStack(JeiStacks.fresh(icon)), width, height);
        slot = gui.getSlotDrawable();
        fire = gui.createDrawable(ICONS, 0, 0, 14, 14);
        fireAnimated = gui.createAnimatedDrawable(gui.createDrawable(ICONS, 14, 0, 14, 14), 160, IDrawableAnimated.StartDirection.TOP, true);
        arrow = gui.createDrawable(ICONS, 0, 14, 22, 16);
        arrowAnimated = gui.createAnimatedDrawable(gui.createDrawable(ICONS, 22, 14, 22, 16), 80, IDrawableAnimated.StartDirection.LEFT, false);
    }

    abstract void layout(IRecipeLayoutBuilder builder, T recipe);
    abstract void paint(T recipe, IRecipeSlotsView slots, GuiGraphicsExtractor graphics);

    @Override public final void setRecipe(IRecipeLayoutBuilder builder, T recipe, IFocusGroup focuses) { layout(builder, recipe); }
    @Override public final void draw(T recipe, IRecipeSlotsView slots, GuiGraphicsExtractor graphics, double mouseX, double mouseY) { paint(recipe, slots, graphics); }

    protected final IRecipeSlotBuilder slot(IRecipeLayoutBuilder builder, RecipeIngredientRole role, int x, int y)
    {
        return builder.addSlot(role, x, y).setBackground(slot, -1, -1);
    }
    protected final IRecipeSlotBuilder items(IRecipeLayoutBuilder builder, RecipeIngredientRole role, int x, int y, List<ItemStack> stacks)
    {
        return slot(builder, role, x, y).addItemStacks(stacks);
    }
    protected final IRecipeSlotBuilder fluids(IRecipeLayoutBuilder builder, RecipeIngredientRole role, int x, int y, List<Fluid> fluids, long mb)
    {
        return addFluids(slot(builder, role, x, y), fluids, mb);
    }
    protected static IRecipeSlotBuilder addFluids(IRecipeSlotBuilder slot, List<Fluid> fluids, long mb)
    {
        for (Fluid fluid : fluids) slot.add(fluid, mb * JeiStacks.PER_MB);
        return slot.setFluidRenderer(1, false, 16, 16);
    }
    protected final void arrow(GuiGraphicsExtractor graphics, int x, int y) { both(graphics, arrow, arrowAnimated, x, y); }
    protected final void fire(GuiGraphicsExtractor graphics, int x, int y) { both(graphics, fire, fireAnimated, x, y); }
    private static void both(GuiGraphicsExtractor graphics, IDrawable base, IDrawable animated, int x, int y)
    {
        base.draw(graphics, x, y);
        animated.draw(graphics, x, y);
    }
    protected static Font font() { return Minecraft.getInstance().font; }
}

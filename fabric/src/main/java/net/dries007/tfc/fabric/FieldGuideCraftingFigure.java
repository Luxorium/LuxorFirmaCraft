/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

final class FieldGuideCraftingFigure implements FieldGuidePages.Figure
{
    private final List<List<ItemStack>> slots = new ArrayList<>();
    private final Font font;
    private final IntSupplier ticks;

    FieldGuideCraftingFigure(JsonObject recipe, Font font, IntSupplier ticks)
    {
        this.font = font;
        this.ticks = ticks;
        for (int i = 0; i < 10; i++) slots.add(List.of());
        if (recipe.has("pattern") && recipe.has("key"))
        {
            final JsonArray pattern = recipe.getAsJsonArray("pattern");
            final JsonObject keys = recipe.getAsJsonObject("key");
            for (int row = 0; row < Math.min(3, pattern.size()); row++)
            {
                final String line = pattern.get(row).getAsString();
                for (int col = 0; col < Math.min(3, line.length()); col++)
                    slots.set(row * 3 + col, FieldGuidePages.ingredientStacks(keys.get(String.valueOf(line.charAt(col)))));
            }
        }
        else if (recipe.has("ingredients"))
        {
            final JsonArray ingredients = recipe.getAsJsonArray("ingredients");
            for (int i = 0; i < Math.min(9, ingredients.size()); i++) slots.set(i, FieldGuidePages.ingredientStacks(ingredients.get(i)));
        }
        final JsonElement output = recipe.get("result");
        final List<ItemStack> result = FieldGuidePages.ingredientStacks(output);
        if (output != null && output.isJsonObject() && output.getAsJsonObject().has("count"))
        {
            final int count = Math.max(1, output.getAsJsonObject().get("count").getAsInt());
            for (int i = 0; i < result.size(); i++) result.set(i, result.get(i).copyWithCount(count));
        }
        slots.set(9, result);
    }

    private ItemStack stack(int index)
    {
        final List<ItemStack> options = slots.get(index);
        return options.isEmpty() ? ItemStack.EMPTY : options.get(Math.floorMod(ticks.getAsInt() / 20, options.size()));
    }

    private static int px(int slot) { return slot == 9 ? 77 : (slot % 3) * 18; }
    private static int py(int slot) { return slot == 9 ? 18 : (slot / 3) * 18; }

    @Override public void draw(GuiGraphicsExtractor gui, int x, int y, int size)
    {
        final float scale = Math.min(1f, size / 95f);
        final int left = x + Math.round((size - 95 * scale) / 2);
        gui.pose().pushMatrix();
        gui.pose().translate(left, y);
        gui.pose().scale(scale, scale);
        for (int i = 0; i < slots.size(); i++)
        {
            final int sx = px(i), sy = py(i);
            gui.fill(sx, sy, sx + 18, sy + 18, 0xff8c7a60);
            gui.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xffcbb99a);
            final ItemStack stack = stack(i);
            if (!stack.isEmpty())
            {
                gui.item(stack, sx + 1, sy + 1);
                gui.itemDecorations(font, stack, sx + 1, sy + 1);
            }
        }
        gui.text(font, "→", 58, 22, 0xff584937, false);
        gui.pose().popMatrix();
        final int selected = slotAt(x, y, size, gui.mouseX(), gui.mouseY());
        if (selected >= 0 && !stack(selected).isEmpty()) gui.setTooltipForNextFrame(font, stack(selected), gui.mouseX(), gui.mouseY());
    }

    @Override public int textOffset(int size) { return 59; }
    @Override public boolean fullWidth() { return true; }

    @Override public ItemStack itemAt(int x, int y, int size, double mouseX, double mouseY)
    {
        final int selected = slotAt(x, y, size, mouseX, mouseY);
        return selected < 0 ? ItemStack.EMPTY : stack(selected);
    }

    private static int slotAt(int x, int y, int size, double mouseX, double mouseY)
    {
        final float scale = Math.min(1f, size / 95f);
        final double mx = (mouseX - x - Math.round((size - 95 * scale) / 2)) / scale;
        final double my = (mouseY - y) / scale;
        for (int i = 0; i < 10; i++)
            if (mx >= px(i) && mx < px(i) + 18 && my >= py(i) && my < py(i) + 18) return i;
        return -1;
    }
}

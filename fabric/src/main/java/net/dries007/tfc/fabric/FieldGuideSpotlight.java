/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.List;
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Spotlight title, cycling item and caption use the source page's 116-wide coordinates. */
final class FieldGuideSpotlight implements FieldGuidePages.Figure
{
    private final List<ItemStack> stacks;
    private final IntSupplier ticks;
    private final Component title;
    private final Font font;

    FieldGuideSpotlight(List<ItemStack> stacks, IntSupplier ticks, Component title, Font font)
    {
        this.stacks = List.copyOf(stacks);
        this.ticks = ticks;
        this.title = title == null ? stacks.getFirst().getHoverName() : title;
        this.font = font;
    }

    private ItemStack current() { return stacks.get(Math.floorMod(ticks.getAsInt() / 20, stacks.size())); }

    @Override public void draw(GuiGraphicsExtractor gui, int x, int y, int size)
    {
        final int left = x + (size - 116) / 2;
        gui.centeredText(font, title, left + 58, y, 0xff292016);
        // The generic slot panel uses native drawing; it does not embed the external book texture.
        gui.fill(left + 25, y + 10, left + 91, y + 36, 0xff8c7a60);
        gui.fill(left + 26, y + 11, left + 90, y + 35, 0xffcbb99a);
        gui.fill(left + 49, y + 14, left + 67, y + 32, 0xff8c7a60);
        gui.fill(left + 50, y + 15, left + 66, y + 31, 0xffddcfb1);
        final ItemStack stack = current();
        gui.item(stack, left + 50, y + 15);
        gui.itemDecorations(font, stack, left + 50, y + 15);
        if (!itemAt(x, y, size, gui.mouseX(), gui.mouseY()).isEmpty())
            gui.setTooltipForNextFrame(font, stack, gui.mouseX(), gui.mouseY());
    }

    @Override public boolean fullWidth() { return true; }
    @Override public int textOffset(int size) { return 40; }
    @Override public ItemStack itemAt(int x, int y, int size, double mouseX, double mouseY)
    {
        final int left = x + (size - 116) / 2 + 50, top = y + 15;
        return mouseX >= left && mouseX < left + 16 && mouseY >= top && mouseY < top + 16 ? current() : ItemStack.EMPTY;
    }
}

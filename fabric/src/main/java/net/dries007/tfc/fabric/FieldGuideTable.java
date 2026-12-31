/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import static net.dries007.tfc.fabric.FieldGuideBook.text;

final class FieldGuideTable implements FieldGuidePages.Figure
{
    private final FieldGuideBook book;
    private final Font font;
    private final JsonObject page;

    FieldGuideTable(FieldGuideBook book, Font font, JsonObject page)
    {
        this.book = book;
        this.font = font;
        this.page = page;
    }

    int textOffset() { return text(page, "type").equals("tfc:table_small") ? 80 : 115; }

    @Override public void draw(GuiGraphicsExtractor gui, int x, int y, int width)
    {
        final int columns = number("columns", 1), firstWidth = number("first_column_width", 40);
        final int colWidth = number("column_width", 15), rowHeight = number("row_height", 10);
        final int startX = x + number("left_buffer", 0), startY = y + number("top_buffer", 0);
        final JsonArray entries = page.getAsJsonArray("strings");
        final int rows = Math.ceilDiv(entries.size(), columns + 1);
        final int totalWidth = firstWidth + columns * colWidth;
        gui.fill(x + 112, y - 8, x + 130, y + 143, 0xfff6e7c8);
        if (page.has("draw_background") && page.get("draw_background").getAsBoolean())
            gui.fill(startX + firstWidth, startY + rowHeight, startX + totalWidth + 1, startY + rows * rowHeight + 1, 0xff343330);
        final Component title = book.format(text(page, "title"));
        gui.text(font, title, x + (242 - font.width(title)) / 2, y + 2, 0xff292016, false);
        for (int i = 0; i < entries.size(); i++)
        {
            if (!entries.get(i).isJsonObject()) continue;
            final JsonObject entry = entries.get(i).getAsJsonObject();
            final int column = i % (columns + 1), row = i / (columns + 1);
            final int left = startX + (column == 0 ? 0 : firstWidth + (column - 1) * colWidth);
            final int top = startY + row * rowHeight, cellWidth = column == 0 ? firstWidth : colWidth;
            if (entry.has("fill"))
            {
                gui.fill(left + 1, top + 1, left + cellWidth, top + rowHeight, color(text(entry, "fill")));
            }
            else
            {
                if (!page.has("draw_background") || !page.get("draw_background").getAsBoolean())
                    gui.outline(left, top, cellWidth + 1, rowHeight + 1, 0xff343330);
                Component value = book.format(text(entry, "text"));
                if (entry.has("bold") && entry.get("bold").getAsBoolean()) value = value.copy().withStyle(net.minecraft.ChatFormatting.BOLD);
                gui.enableScissor(left + 1, top, left + cellWidth, top + rowHeight);
                gui.text(font, value, left + 2, top, 0xff292016, false);
                gui.disableScissor();
            }
        }
        final JsonArray legend = page.getAsJsonArray("legend");
        if (legend != null && !legend.isEmpty())
        {
            final int legendX = x + 130;
            int legendY = startY + rows * rowHeight + 6;
            gui.text(font, Component.translatable("tfc.tooltip.legend").withStyle(net.minecraft.ChatFormatting.BOLD), legendX, legendY, 0xff292016, false);
            legendY += 9;
            for (JsonElement element : legend)
            {
                if (!element.isJsonObject()) continue;
                final JsonObject key = element.getAsJsonObject();
                gui.fill(legendX + 1, legendY + 1, legendX + 10, legendY + 8, color(text(key, "color")));
                gui.text(font, book.format(text(key, "text")), legendX + 12, legendY, 0xff292016, false);
                legendY += 9;
            }
        }
    }

    private int number(String key, int fallback) { return page.has(key) ? page.get(key).getAsInt() : fallback; }

    private static int color(String value)
    {
        try { return 0xff000000 | Integer.decode(value); }
        catch (NumberFormatException e) { return 0xff000000; }
    }
}

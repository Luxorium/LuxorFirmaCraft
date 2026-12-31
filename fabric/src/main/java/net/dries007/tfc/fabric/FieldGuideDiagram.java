/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import static net.dries007.tfc.fabric.FieldGuideBook.*;

/** Layer plans are read top to bottom, in the order used by the original structure patterns. */
final class FieldGuideDiagram implements FieldGuidePages.Figure
{
    private final List<JsonObject> frames = new ArrayList<>();
    private final Font font;
    private int stage;

    FieldGuideDiagram(Font font, JsonObject page)
    {
        this.font = font;
        if (page.has("multiblock")) frames.add(page.getAsJsonObject("multiblock"));
        if (page.has("multiblocks"))
        {
            for (JsonElement frame : page.getAsJsonArray("multiblocks"))
            {
                if (frame.isJsonObject()) frames.add(frame.getAsJsonObject());
            }
        }
    }

    boolean hasFrames()
    {
        return !frames.isEmpty();
    }

    void step(int offset)
    {
        stage = Math.floorMod(stage + offset, frames.size());
    }

    @Override
    public void draw(GuiGraphicsExtractor gui, int x, int y, int size)
    {
        final JsonObject frame = frames.get(stage);
        final JsonArray layers = frame.getAsJsonArray("pattern");
        final JsonObject blocks = frame.getAsJsonObject("mapping");
        final int depth = layers.get(0).getAsJsonArray().size();
        final int width = layers.get(0).getAsJsonArray().get(0).getAsString().length();
        final int across = layers.size() > 3 ? 2 : 1;
        final int down = Math.ceilDiv(layers.size(), across);
        final int side = Math.min(24, Math.min(size / (width * across + across - 1), (size - 19) / (depth * down + down - 1)));
        final int originX = x + (size - (width * across + across - 1) * side) / 2;
        final int originY = y + (size - 19 - (depth * down + down - 1) * side) / 2;
        for (int layer = 0; layer < layers.size(); layer++)
        {
            final int left = originX + layer % across * (width + 1) * side;
            final int top = originY + layer / across * (depth + 1) * side;
            final JsonArray rows = layers.get(layer).getAsJsonArray();
            for (int row = 0; row < rows.size(); row++)
            {
                final String cells = rows.get(row).getAsString();
                for (int col = 0; col < cells.length(); col++)
                {
                    final String symbol = String.valueOf(cells.charAt(col));
                    final String block = text(blocks, symbol);
                    final int px = left + col * side, py = top + row * side;
                    gui.fill(px, py, px + side - 1, py + side - 1, 0xffd1c29e);
                    if (block.isBlank() || block.equals("air") || block.equals("minecraft:air")) continue;
                    final int state = block.indexOf('[');
                    final String id = state < 0 ? block : block.substring(0, state);
                    final Identifier name = Identifier.tryParse(id);
                    final var item = name == null ? null : BuiltInRegistries.ITEM.getOptional(name).orElse(null);
                    if (item != null && side >= 16)
                    {
                        gui.item(new ItemStack(item), px + (side - 16) / 2, py + (side - 16) / 2);
                    }
                    else
                    {
                        gui.fill(px, py, px + side - 1, py + side - 1, 0xff423525 | (id.hashCode() & 0x004d7373));
                        if (side >= 10) gui.centeredText(font, symbol, px + side / 2, py + side / 2 - 4, 0xffffffff);
                    }
                    if (gui.mouseX() >= px && gui.mouseX() < px + side && gui.mouseY() >= py && gui.mouseY() < py + side)
                    {
                        final String details = label(id) + (state < 0 ? "" : "\n" + block.substring(state));
                        gui.setTooltipForNextFrame(font.split(Component.literal(details), 200), gui.mouseX(), gui.mouseY());
                    }
                }
            }
        }
        if (frames.size() > 1)
        {
            final String caption = "<    " + (stage + 1) + " / " + frames.size() + "    >";
            gui.text(font, caption, x + (size - font.width(caption)) / 2, y + size - 13, 0xff1f5e55, false);
        }
    }
}

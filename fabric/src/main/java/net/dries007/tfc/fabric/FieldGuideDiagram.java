/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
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
    private final boolean canVisualize, multi;
    private final Component title;
    private final Map<String, ItemStack> models = new HashMap<>();
    private final FieldGuideBlockModel blockModels = new FieldGuideBlockModel();
    private int stage, ticks, rotation, animationTicks;

    FieldGuideDiagram(Font font, JsonObject page)
    {
        this.font = font;
        this.canVisualize = !page.has("enable_visualize") || page.get("enable_visualize").getAsBoolean();
        this.multi = page.has("multiblocks");
        this.title = Component.literal(text(page, "name"));
        if (page.has("multiblock")) addFrame(page.get("multiblock"));
        if (page.has("multiblock_id")) addFrame(page.get("multiblock_id"));
        if (page.has("multiblocks"))
        {
            for (JsonElement frame : page.getAsJsonArray("multiblocks"))
            {
                addFrame(frame);
            }
        }
    }

    private void addFrame(JsonElement element)
    {
        if (element.isJsonObject()) frames.add(element.getAsJsonObject());
        else if (element.isJsonPrimitive())
        {
            final JsonObject frame = FieldGuideStructures.get(element.getAsString());
            if (frame != null) frames.add(frame);
        }
    }

    boolean hasFrames()
    {
        return !frames.isEmpty();
    }

    void step(int offset)
    {
        stage = Math.floorMod(stage + offset, frames.size());
        ticks = 0;
    }

    void click(double x, double y, int size)
    {
        if (canVisualize && x >= size - 14 && y < 14)
        {
            FieldGuideWorldPreview.start(frames.get(stage), rotation);
            return;
        }
        if (frames.size() > 1 && y >= size - 17) step(x < size / 2.0 ? -1 : 1);
        else rotation = (rotation + 1) % 4;
    }

    void tick()
    {
        animationTicks++;
        if (frames.size() > 1 && ++ticks >= 20) step(1);
    }

    private boolean drawStructure(GuiGraphicsExtractor gui, int x, int y, int size, JsonArray layers, JsonObject blocks, int width, int depth)
    {
        // Draw rear cells first, bottom layer up.
        final int across = rotation % 2 == 0 ? width : depth, deep = rotation % 2 == 0 ? depth : width;
        final int available = size - (frames.size() > 1 ? 17 : 0);
        final float unit = Math.min(36f, Math.min(2f * size / (across + deep),
            available / ((across + deep) * 0.25f + layers.size() * 0.6124f)));
        final float center = x + size * 0.5f + (deep - across) * 0.25f * unit;
        final float base = y + available * 0.5f - (across + deep - 2) * 0.125f * unit + (layers.size() - 1) * 0.3062f * unit;
        String hover = null;
        for (int layer = layers.size() - 1; layer >= 0; --layer)
        {
            final JsonArray rows = layers.get(layer).getAsJsonArray();
            for (int diagonal = 0; diagonal < across + deep - 1; diagonal++)
            {
                for (int col = 0; col < across; col++)
                {
                    final int row = diagonal - col;
                    if (row < 0 || row >= deep) continue;
                    final int originalCol = switch (rotation) { case 1 -> row; case 2 -> width - col - 1; case 3 -> width - row - 1; default -> col; };
                    final int originalRow = switch (rotation) { case 1 -> depth - col - 1; case 2 -> depth - row - 1; case 3 -> col; default -> row; };
                    if (originalRow >= rows.size()) continue;
                    final String cells = rows.get(originalRow).getAsString();
                    if (originalCol >= cells.length()) continue;
                    final String value = text(blocks, String.valueOf(cells.charAt(originalCol)));
                    if (empty(value)) continue;
                    final float px = center + (col - row) * unit * 0.5f;
                    final float py = base + (row + col) * unit * 0.25f - (layers.size() - layer - 1) * unit * 0.6124f;
                    final float scale = unit * 1.13137f / 16f;
                    gui.pose().pushMatrix();
                    gui.pose().translate(px, py);
                    gui.pose().scale(scale, scale);
                    final int faces = fluidFaces(layers, blocks, layer, originalCol, originalRow, value);
                    final String preview = text(frames.get(stage), "preview");
                    final boolean wheel = preview.equals("water_wheel") && value.equals("tfc:wood/water_wheel/oak");
                    final boolean windmill = preview.equals("windmill") && value.startsWith("tfc:wood/windmill/");
                    final boolean axle = value.startsWith("tfc:wood/axle/");
                    if (!wheel && !windmill && !axle && !blockModels.draw(gui, value, rotation, faces))
                    {
                        final ItemStack fallback = models.computeIfAbsent(value, FieldGuidePages::stack);
                        if (!fallback.isEmpty()) gui.item(fallback, -8, -8);
                        else gui.fill(-5, -5, 5, 5, 0xff8d785c);
                    }
                    gui.pose().popMatrix();
                    if (wheel) FieldGuideWheelPreview.draw(gui, px, py, unit, rotation, animationTicks);
                    if (windmill || axle || value.startsWith("tfc:crankshaft["))
                        FieldGuideBlockEntityPreview.mechanical(gui, value, px, py, unit, rotation,
                            preview.equals("clutch_on") && axle && originalCol > 2 ? 0 : animationTicks);
                    if (preview.equals("rotating_quern") && value.equals("tfc:quern"))
                        FieldGuideBlockEntityPreview.quern(gui, px, py, unit, rotation, animationTicks);
                    if (text(frames.get(stage), "preview").equals("rock_anvil") && value.equals("tfc:rock/anvil/gabbro"))
                        FieldGuideBlockEntityPreview.anvil(gui, px, py, unit, rotation);
                    if (Math.abs(gui.mouseX() - px) + Math.abs(gui.mouseY() - py) < 0.55f * unit) hover = value;
                }
            }
        }
        if (hover != null)
        {
            final int index = hover.indexOf('[');
            final String detail = label(index < 0 ? hover : hover.substring(0, index)) + (index < 0 ? "" : "\n" + hover.substring(index));
            gui.setTooltipForNextFrame(font.split(Component.literal(detail), 200), gui.mouseX(), gui.mouseY());
        }
        return true;
    }

    private static boolean empty(String key)
    {
        return key.isBlank() || key.equalsIgnoreCase("air") || key.equalsIgnoreCase("minecraft:air");
    }

    private static int fluidFaces(JsonArray layers, JsonObject mapping, int layer, int col, int row, String value)
    {
        if (!value.equals("minecraft:water")) return 63;
        int faces = 63;
        for (net.minecraft.core.Direction direction : net.minecraft.core.Direction.values())
        {
            final int l = layer - direction.getStepY(), r = row + direction.getStepZ(), c = col + direction.getStepX();
            if (l < 0 || l >= layers.size()) continue;
            final JsonArray rows = layers.get(l).getAsJsonArray();
            if (r < 0 || r >= rows.size()) continue;
            final String cells = rows.get(r).getAsString();
            if (c >= 0 && c < cells.length() && value.equals(text(mapping, String.valueOf(cells.charAt(c)))))
                faces &= ~(1 << direction.ordinal());
        }
        return faces;
    }

    @Override public boolean fullWidth() { return true; }
    @Override public int textOffset(int size) { return 115; }

    @Override
    public void draw(GuiGraphicsExtractor gui, int x, int y, int size)
    {
        final JsonObject frame = frames.get(stage);
        final JsonArray layers = frame.getAsJsonArray("pattern");
        final JsonObject blocks = frame.getAsJsonObject("mapping");
        final int depth = layers.get(0).getAsJsonArray().size();
        final int width = layers.get(0).getAsJsonArray().get(0).getAsString().length();
        if (!multi)
        {
            gui.centeredText(font, title, x + size / 2, y, 0xff292016);
            gui.outline(x + 5, y + 7, size - 10, size - 10, 0xffa78962);
        }
        final int inset = multi ? 0 : 5, vertical = multi ? 0 : 7, figureSize = multi ? size : size - 10;
        if (!drawStructure(gui, x + inset, y + vertical, figureSize, layers, blocks, width, depth))
            drawLayers(gui, x + inset, y + vertical, figureSize, layers, blocks, width, depth);
        if (canVisualize)
        {
            gui.text(font, "◈", x + size - 12, y + 2, 0xff1f5e55, false);
            if (gui.mouseX() >= x + size - 14 && gui.mouseX() < x + size && gui.mouseY() >= y && gui.mouseY() < y + 14)
                gui.setTooltipForNextFrame(Component.translatable("tfc.fabric.guide.visualize"), gui.mouseX(), gui.mouseY());
        }
        if (frames.size() > 1)
        {
            final String caption = "<    " + (stage + 1) + " / " + frames.size() + "    >";
            gui.text(font, caption, x + (size - font.width(caption)) / 2, y + size - 13, 0xff1f5e55, false);
        }
    }

    private void drawLayers(GuiGraphicsExtractor gui, int x, int y, int size, JsonArray layers, JsonObject blocks, int width, int depth)
    {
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
                    if (empty(block)) continue;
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
    }
}

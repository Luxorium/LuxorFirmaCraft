/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import static net.dries007.tfc.fabric.FieldGuideBook.*;

final class FieldGuidePages
{
    record Page(List<FormattedCharSequence> lines, Figure figure) {}

    interface Figure
    {
        void draw(GuiGraphicsExtractor gui, int x, int y, int size);
    }

    private final Font font;
    private final int width;
    private final int rows;
    private final FieldGuideBook book;
    final int figureSize;
    final List<Page> pages = new ArrayList<>();
    final Map<String, Integer> anchors = new HashMap<>();

    FieldGuidePages(FieldGuideBook book, Chapter entry, Font font, int width, int height)
    {
        this.book = book;
        this.font = font;
        this.width = width;
        rows = Math.max(1, height / 12);
        figureSize = Math.min(height, width / 2 - 8);
        for (JsonElement element : entry.data().getAsJsonArray("pages"))
        {
            final JsonObject page = element.getAsJsonObject();
            if (page.has("anchor")) anchors.put(text(page, "anchor"), pages.size());
            final String title = text(page, page.has("title") ? "title" : "name");
            final MutableComponent body = Component.empty();
            if (!title.isBlank()) body.append(book.format("$(bold)" + title + "$()\n\n"));
            if (page.has("strings")) table(body, page);
            body.append(book.format(text(page, "text")));

            if (page.has("images"))
            {
                for (JsonElement image : page.getAsJsonArray("images"))
                {
                    final Identifier texture = Identifier.tryParse(image.getAsString());
                    add(body, texture == null ? null : (gui, x, y, size) ->
                        gui.blit(GuiPipeline.TEXTURED, texture, x, y, 0, 0, size, size, 1, 1, 1, 1));
                }
            }
            else if (page.has("multiblock") || page.has("multiblocks"))
            {
                final FieldGuideDiagram diagram = new FieldGuideDiagram(font, page);
                add(body, diagram.hasFrames() ? diagram : null);
            }
            else if (page.has("recipes"))
            {
                for (JsonElement recipe : page.getAsJsonArray("recipes")) recipe(body, recipe.getAsString());
            }
            else if (page.has("recipe"))
            {
                recipe(body, text(page, "recipe"));
                if (page.has("recipe2")) recipe(Component.empty(), text(page, "recipe2"));
            }
            else
            {
                if (page.has("item")) body.append("\n\n").append(label(text(page, "item").split("\\[", 2)[0]));
                if (page.has("entity") && title.isBlank()) body.append("\n\n").append(label(text(page, "entity").split("\\{", 2)[0]));
                if (page.has("multiblock_id") && title.isBlank()) body.append("\n\n").append(label(text(page, "multiblock_id")));
                if (!body.getString().isBlank()) add(body, null);
            }
        }
        if (pages.isEmpty()) add(Component.literal(entry.name()), null);
    }

    private void add(Component body, Figure figure)
    {
        final List<FormattedCharSequence> lines = font.split(body, width - (figure == null ? 0 : figureSize + 12));
        for (int i = 0; i == 0 || i < lines.size(); i += rows)
        {
            pages.add(new Page(lines.subList(i, Math.min(i + rows, lines.size())), figure));
        }
    }

    private void table(MutableComponent body, JsonObject page)
    {
        final int columns = page.get("columns").getAsInt() + 1;
        int cell = 0;
        for (JsonElement element : page.getAsJsonArray("strings"))
        {
            final JsonObject value = element.getAsJsonObject();
            if (cell > 0 && cell % columns == 0) body.append("\n");
            if (value.has("fill"))
            {
                body.append(Component.literal("■").withColor(Integer.decode(text(value, "fill"))));
            }
            else
            {
                if (cell % columns > 0) body.append("  ");
                body.append(book.format(text(value, "text")));
            }
            cell++;
        }
        body.append("\n");
        for (JsonElement element : page.getAsJsonArray("legend"))
        {
            final JsonObject key = element.getAsJsonObject();
            body.append(Component.literal("■ ").withColor(Integer.decode(text(key, "color")))).append(text(key, "text") + "  ");
        }
        body.append("\n");
    }

    private void recipe(Component caption, String id)
    {
        final JsonObject recipe = book.recipe(id);
        final MutableComponent body = Component.empty();
        for (String key : List.of("result", "result_item", "result_fluid", "output_item", "output_fluid"))
        {
            if (recipe.has(key)) body.append(Component.literal(ingredient(recipe.get(key))).withColor(0x8e4326)).append("\n");
        }
        if (body.getString().isBlank()) body.append(label(id)).append("\n");
        if (recipe.has("key"))
        {
            final JsonObject keys = recipe.getAsJsonObject("key");
            for (String key : keys.keySet()) body.append(key + " · " + ingredient(keys.get(key)) + "\n");
        }
        for (String key : List.of("ingredient", "first_input", "second_input", "input_item", "input_fluid", "batch"))
        {
            if (recipe.has(key)) body.append(ingredient(recipe.get(key)) + "\n");
        }
        if (recipe.has("temperature")) body.append(Component.translatable("tfc.tooltip.temperature_celsius", text(recipe, "temperature"))).append("\n");
        for (String key : List.of("ingredients", "rules", "operations"))
        {
            if (!recipe.has(key)) continue;
            final List<String> values = new ArrayList<>();
            for (JsonElement ingredient : recipe.getAsJsonArray(key)) values.add(ingredient(ingredient));
            body.append(String.join(key.equals("ingredients") ? " + " : " → ", values) + "\n");
        }
        body.append("\n").append(caption);
        if (recipe.has("pattern"))
        {
            final JsonArray pattern = recipe.getAsJsonArray("pattern");
            final boolean knapping = recipe.has("knapping_type");
            final boolean keepOutside = !recipe.has("default_on") || recipe.get("default_on").getAsBoolean();
            add(body, (gui, x, y, size) -> {
                final int grid = knapping ? 5 : 3;
                final int step = Math.min(22, size / grid);
                final int inset = (size - grid * step) / 2;
                for (int row = 0; row < grid; row++)
                {
                    final String line = row < pattern.size() ? pattern.get(row).getAsString() : "";
                    for (int col = 0; col < grid; col++)
                    {
                        final char symbol = col < line.length() ? line.charAt(col) : knapping && keepOutside ? '#' : ' ';
                        final int left = x + inset + col * step, top = y + inset + row * step;
                        gui.fill(left, top, left + step - 1, top + step - 1, symbol == ' ' ? 0xffcdbb97 : 0xff625747);
                        if (!knapping && symbol != ' ') gui.centeredText(font, String.valueOf(symbol), left + step / 2, top + step / 2 - 4, 0xffffffff);
                    }
                }
            });
        }
        else add(body, null);
    }
}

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
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import static net.dries007.tfc.fabric.FieldGuideBook.*;

final class FieldGuidePages
{
    static final int LINE_HEIGHT = 9;
    record Page(List<FormattedCharSequence> lines, Figure figure, int figureSize)
    {
        int textOffset() { return figure instanceof FieldGuideTable table ? table.textOffset() : figure == null ? 0 : figure.textOffset(figureSize); }
    }

    interface Figure
    {
        void draw(GuiGraphicsExtractor gui, int x, int y, int size);
        default int textOffset(int size) { return size + 4; }
        default boolean fullWidth() { return false; }
        default ItemStack itemAt(int x, int y, int size, double mouseX, double mouseY) { return ItemStack.EMPTY; }
    }

    private static final java.util.concurrent.atomic.AtomicInteger PREVIEW_IDS = new java.util.concurrent.atomic.AtomicInteger(-1);
    private final Font font;
    private final int width;
    private final int rows;
    private final FieldGuideBook book;
    private int ticks;
    final List<Page> pages = new ArrayList<>();
    final Map<String, Integer> anchors = new HashMap<>();
    final Map<Integer, Integer> sourcePages = new HashMap<>();

    FieldGuidePages(FieldGuideBook book, Chapter entry, Font font, int width, int height)
    {
        this.book = book;
        this.font = font;
        this.width = width;
        rows = Math.max(1, height / LINE_HEIGHT);
        int sourcePage = 0;
        for (JsonElement element : entry.data().getAsJsonArray("pages"))
        {
            final JsonObject page = element.getAsJsonObject();
            if (page.has("strings") && pages.size() % 2 != 0) pages.add(new Page(List.of(), null, 0));
            sourcePages.put(sourcePage++, pages.size());
            if (page.has("anchor")) anchors.put(text(page, "anchor"), pages.size());
            final String title = text(page, page.has("title") ? "title" : "name");
            final MutableComponent body = Component.empty();
            if (!title.isBlank()) body.append(book.format("$(bold)" + title + "$()\n\n"));
            body.append(book.format(text(page, "text")));

            if (page.has("strings"))
            {
                final FieldGuideTable table = new FieldGuideTable(book, font, page);
                final List<FormattedCharSequence> lines = font.split(book.format(text(page, "text")), width);
                final int visible = Math.min(lines.size(), Math.max(1, (height - table.textOffset()) / LINE_HEIGHT));
                pages.add(new Page(List.copyOf(lines.subList(0, visible)), table, width));
                if (visible < lines.size())
                {
                    pages.add(new Page(List.of(), null, 0));
                    for (int i = visible; i < lines.size(); i += rows)
                        pages.add(new Page(List.copyOf(lines.subList(i, Math.min(i + rows, lines.size()))), null, 0));
                }
            }
            else if (page.has("images"))
            {
                final List<Identifier> images = new ArrayList<>();
                for (JsonElement image : page.getAsJsonArray("images"))
                {
                    final Identifier texture = Identifier.tryParse(image.getAsString());
                    if (texture != null) images.add(texture);
                }
                final boolean border = !page.has("border") || page.get("border").getAsBoolean();
                add(body, images.isEmpty() ? null : (gui, x, y, size) -> {
                    final Identifier texture = images.get(Math.floorMod(ticks / 20, images.size()));
                    if (border) gui.outline(x - 1, y - 1, size + 2, size + 2, 0xff826845);
                    gui.blit(GuiPipeline.TEXTURED, texture, x, y, 0, 0, size, size, 1, 1, 1, 1);
                });
            }
            else if (page.has("multiblock") || page.has("multiblocks") || page.has("multiblock_id"))
            {
                final FieldGuideDiagram diagram = new FieldGuideDiagram(font, page);
                add(diagram.hasFrames() ? book.format(text(page, "text")) : body, diagram.hasFrames() ? diagram : null);
            }
            else if (page.has("recipes"))
            {
                final List<JsonObject> recipes = new ArrayList<>();
                for (JsonElement recipe : page.getAsJsonArray("recipes")) recipes.add(book.recipe(recipe.getAsString()));
                if (text(page, "type").equals("tfc:rock_knapping_recipe")) add(body, knapping(recipes));
                else for (JsonElement recipe : page.getAsJsonArray("recipes")) recipe(body, recipe.getAsString());
            }
            else if (page.has("recipe"))
            {
                final JsonObject firstRecipe = book.recipe(text(page, "recipe"));
                final JsonObject secondRecipe = page.has("recipe2") ? book.recipe(text(page, "recipe2")) : new JsonObject();
                if (text(page, "type").equals("patchouli:crafting") && (isCrafting(firstRecipe) || isCrafting(secondRecipe)))
                {
                    final FieldGuideCraftingFigure first = new FieldGuideCraftingFigure(firstRecipe, font, () -> ticks);
                    if (page.has("recipe2"))
                    {
                        final FieldGuideCraftingFigure second = new FieldGuideCraftingFigure(secondRecipe, font, () -> ticks);
                        add(body, new Figure() {
                            public void draw(GuiGraphicsExtractor gui, int x, int y, int size) { first.draw(gui, x, y, size); second.draw(gui, x, y + 60, size); }
                            public int textOffset(int size) { return 119; }
                            public boolean fullWidth() { return true; }
                            public ItemStack itemAt(int x, int y, int size, double mx, double my) {
                                return my < y + 60 ? first.itemAt(x, y, size, mx, my) : second.itemAt(x, y + 60, size, mx, my);
                            }
                        });
                    }
                    else add(body, first);
                }
                else
                {
                    recipe(body, text(page, "recipe"));
                    if (page.has("recipe2")) recipe(Component.empty(), text(page, "recipe2"));
                }
            }
            else if (page.has("entity"))
            {
                final String specification = text(page, "entity");
                final String key = specification.split("\\{", 2)[0];
                final var client = net.minecraft.client.Minecraft.getInstance();
                final Identifier id = Identifier.tryParse(key);
                final var type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
                net.minecraft.world.entity.Entity preview = null;
                if (type != null && client.level != null)
                {
                    try
                    {
                        preview = type.create(client.level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                        if (preview != null)
                            preview.setId(PREVIEW_IDS.getAndUpdate(idValue -> idValue == Integer.MIN_VALUE ? -1 : idValue - 1));
                        final int dataStart = specification.indexOf('{');
                        if (preview != null && dataStart >= 0)
                        {
                            final var data = net.minecraft.nbt.TagParser.parseCompoundFully(specification.substring(dataStart));
                            preview.load(net.minecraft.world.level.storage.TagValueInput.create(
                                net.minecraft.util.ProblemReporter.DISCARDING, client.level.registryAccess(), data));
                        }
                    }
                    catch (RuntimeException | com.mojang.brigadier.exceptions.CommandSyntaxException error)
                    {
                        System.getLogger("LuxorFirmaCraft").log(System.Logger.Level.WARNING, "Unable to create guide preview for " + key, error);
                    }
                }
                final var entity = preview;
                final boolean available = entity != null && client.getEntityRenderDispatcher().getRenderer(entity) != null;
                final float requestedScale = page.has("scale") ? page.get("scale").getAsFloat() : 1f;
                final Component heading = !title.isBlank() ? book.format(title) : available ? entity.getName() : Component.literal(label(key));
                final boolean rotate = !page.has("rotate") || page.get("rotate").getAsBoolean();
                final float defaultRotation = page.has("default_rotation") ? page.get("default_rotation").getAsFloat() : -45f;
                add(book.format(text(page, "text")), new FieldGuideEntityFigure(font, heading, available ? entity : null,
                    requestedScale, () -> ticks, rotate, defaultRotation));
            }
            else if (page.has("item"))
            {
                final String item = text(page, "item");
                final List<ItemStack> displays = spotlightStacks(item);
                if (displays.isEmpty())
                {
                    body.append("\n\n").append(label(item.split("\\[", 2)[0]));
                    add(body, null);
                }
                else add(book.format(text(page, "text")), new FieldGuideSpotlight(displays, () -> ticks,
                    title.isBlank() ? null : book.format(title), font));
            }
            else
            {
                if (page.has("entity") && title.isBlank()) body.append("\n\n").append(label(text(page, "entity").split("\\{", 2)[0]));
                if (page.has("multiblock_id") && title.isBlank()) body.append("\n\n").append(label(text(page, "multiblock_id")));
                if (!body.getString().isBlank() || text(page, "type").endsWith(":empty")) add(body, null);
            }
        }
        if (pages.isEmpty()) add(Component.literal(entry.name()), null);
    }

    void tick()
    {
        ticks++;
        for (Page page : pages)
            if (page.figure() instanceof FieldGuideDiagram diagram) diagram.tick();
    }

    private void add(Component body, Figure figure)
    {
        final List<FormattedCharSequence> lines = font.split(body, width);
        final int size = figure == null ? 0 : figure.fullWidth() ? width : Math.min(100, Math.max(64, (rows - lines.size()) * LINE_HEIGHT - 4));
        final int offset = figure == null ? 0 : figure.textOffset(size);
        final int first = Math.min(lines.size(), figure == null ? rows : Math.max(1, rows - Math.ceilDiv(offset, LINE_HEIGHT)));
        pages.add(new Page(List.copyOf(lines.subList(0, first)), figure, size));
        for (int i = first; i < lines.size(); i += rows)
            pages.add(new Page(List.copyOf(lines.subList(i, Math.min(i + rows, lines.size()))), null, 0));
    }

    static ItemStack stack(String key)
    {
        if (key.indexOf('[') >= 0)
        {
            final var level = net.minecraft.client.Minecraft.getInstance().level;
            if (level != null)
            {
                try
                {
                    return new net.minecraft.commands.arguments.item.ItemParser(level.registryAccess())
                        .parse(new com.mojang.brigadier.StringReader(key)).createItemStack(1);
                }
                catch (com.mojang.brigadier.exceptions.CommandSyntaxException | RuntimeException ignored) { }
            }
        }
        final Identifier id = Identifier.tryParse(key.split("\\[", 2)[0]);
        if (id == null) return ItemStack.EMPTY;
        if (id.equals(LFC.id("groundcover/stick"))) return new ItemStack(net.minecraft.world.item.Items.STICK);
        final ItemStack known = BuiltInRegistries.ITEM.getOptional(id).map(ItemStack::new).orElse(ItemStack.EMPTY);
        if (!known.isEmpty() || !id.getNamespace().equals("tfc")) return known;
        final Identifier model = LFC.id("field_guide/" + id.getPath());
        if (net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(LFC.id("items/" + model.getPath() + ".json")).isEmpty())
            return ItemStack.EMPTY;
        final ItemStack display = new ItemStack(LFC.item("field_guide"));
        display.set(DataComponents.ITEM_MODEL, model);
        display.set(DataComponents.CUSTOM_NAME, Component.literal(label(id.toString())));
        return display;
    }

    private static ItemStack ingredientStack(JsonElement spec)
    {
        if (spec == null || spec.isJsonNull()) return ItemStack.EMPTY;
        if (spec.isJsonPrimitive()) return stack(spec.getAsString());
        if (spec.isJsonArray())
        {
            for (JsonElement option : spec.getAsJsonArray())
            {
                final ItemStack candidate = ingredientStack(option);
                if (!candidate.isEmpty()) return candidate;
            }
        }
        else if (spec.isJsonObject())
        {
            final JsonObject value = spec.getAsJsonObject();
            for (String key : List.of("item", "id", "stack", "ingredient", "children"))
            {
                if (value.has(key)) return ingredientStack(value.get(key));
            }
            if (value.has("tag"))
            {
                final Identifier id = Identifier.tryParse(text(value, "tag"));
                if (id != null)
                {
                    final var tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, id);
                    return BuiltInRegistries.ITEM.get(tag).flatMap(group -> group.stream().findFirst())
                        .map(holder -> new ItemStack(holder.value())).orElse(ItemStack.EMPTY);
                }
            }
        }
        return ItemStack.EMPTY;
    }

    static List<ItemStack> spotlightStacks(String specification)
    {
        final List<ItemStack> result = new ArrayList<>();
        for (String option : specification.split(",(?=[a-z_]+:)(?![^\\[]*\\])"))
        {
            if (option.startsWith("tag:"))
            {
                final JsonObject tag = new JsonObject();
                tag.addProperty("tag", option.substring(4));
                result.addAll(ingredientStacks(tag));
            }
            else
            {
                final ItemStack candidate = stack(option);
                if (!candidate.isEmpty()) result.add(candidate);
            }
        }
        return result;
    }

    private void recipe(Component caption, String id)
    {
        final JsonObject recipe = book.recipe(id);
        if (text(recipe, "type").equals("tfc:knapping") && recipe.has("pattern"))
        {
            add(caption, knapping(List.of(recipe)));
            return;
        }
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
        if (recipe.has("temperature")) body.append(heat(recipe.get("temperature").getAsFloat())).append("\n");
        if (recipe.has("duration"))
        {
            final long duration = recipe.get("duration").getAsLong();
            if (duration > 0)
                body.append(duration >= 24000 ? Component.translatable("tfc.tooltip.time_delta_days", Math.round(duration / 24000d))
                    : Component.translatable("tfc.field_guide.hours", Math.round(duration / 1000d))).append("\n");
        }
        if (recipe.has("tier")) body.append(Component.translatable("tfc.tooltip.anvil_tier_required",
            Component.translatable("tfc.tooltip.tier_" + recipe.get("tier").getAsInt()))).append("\n");
        for (String key : List.of("ingredients", "rules", "operations"))
        {
            if (!recipe.has(key)) continue;
            final List<String> values = new ArrayList<>();
            for (JsonElement ingredient : recipe.getAsJsonArray(key))
            {
                if (key.equals("operations") && ingredient.isJsonPrimitive())
                {
                    final String operation = ingredient.getAsString().replace(':', '.').replace('/', '.');
                    values.add(Component.translatable("glass_operation." + operation).getString());
                }
                else values.add(ingredient(ingredient));
            }
            body.append(String.join(key.equals("ingredients") ? " + " : " → ", values) + "\n");
        }
        body.append("\n").append(caption);
        final String type = text(recipe, "type");
        if (List.of("tfc:heating", "tfc:anvil", "tfc:welding", "tfc:quern", "tfc:loom", "tfc:glassworking",
            "tfc:barrel_sealed", "tfc:barrel_instant", "tfc:scraping").contains(type))
        {
            add(caption, new FieldGuideRecipeFigure(recipe, font, () -> ticks));
        }
        else if (recipe.has("pattern"))
        {
            final JsonArray pattern = recipe.getAsJsonArray("pattern");
            final boolean knapping = recipe.has("knapping_type");
            final boolean keepOutside = !recipe.has("default_on") || recipe.get("default_on").getAsBoolean();
            final Map<Character, ItemStack> ingredients = new HashMap<>();
            if (recipe.has("key")) recipe.getAsJsonObject("key").entrySet().forEach(part -> {
                if (!part.getKey().isEmpty()) ingredients.put(part.getKey().charAt(0), ingredientStack(part.getValue()));
            });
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
                        if (!knapping && symbol != ' ')
                        {
                            final ItemStack stack = ingredients.getOrDefault(symbol, ItemStack.EMPTY);
                            if (stack.isEmpty()) gui.centeredText(font, String.valueOf(symbol), left + step / 2, top + step / 2 - 4, 0xffffffff);
                            else gui.item(stack, left + (step - 16) / 2, top + (step - 16) / 2);
                        }
                    }
                }
            });
        }
        else add(body, null);
    }

    private static boolean isCrafting(JsonObject recipe)
    {
        final String type = text(recipe, "type");
        return type.equals("minecraft:crafting_shaped") || type.equals("minecraft:crafting_shapeless")
            || type.equals("tfc:advanced_shaped_crafting") || type.equals("tfc:advanced_shapeless_crafting");
    }
    private record KnappingEntry(JsonObject recipe, ItemStack input, ItemStack output, boolean hasOffTexture) {}

    static List<ItemStack> ingredientStacks(JsonElement spec)
    {
        final List<ItemStack> stacks = new ArrayList<>();
        if (spec == null || spec.isJsonNull()) return stacks;
        if (spec.isJsonArray())
        {
            for (JsonElement option : spec.getAsJsonArray()) stacks.addAll(ingredientStacks(option));
        }
        else if (spec.isJsonObject())
        {
            final JsonObject object = spec.getAsJsonObject();
            if (text(object, "type").equals("tfc:fluid_content"))
            {
                if (object.has("fluid") && object.get("fluid").isJsonObject())
                {
                    final JsonObject fluid = object.getAsJsonObject("fluid");
                    final String name = text(fluid, "fluid");
                    final int amount = fluid.has("amount") ? fluid.get("amount").getAsInt() : 0;
                    if (amount > 0 && amount <= 1000 && name.equals("minecraft:water"))
                        stacks.add(new ItemStack(net.minecraft.world.item.Items.WATER_BUCKET));
                    else if (amount > 0 && amount <= 1000 && name.equals("minecraft:lava"))
                        stacks.add(new ItemStack(net.minecraft.world.item.Items.LAVA_BUCKET));
                    else
                    {
                        final Identifier id = Identifier.tryParse(name);
                        final var value = id == null ? null : BuiltInRegistries.FLUID.getOptional(id).orElse(null);
                        if (value != null && amount > 0)
                        {
                            final var variant = net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(value);
                            final long droplets = amount * (net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.BUCKET / 1000L);
                            if (PotteryJug.canContain(variant) && droplets <= PotteryJug.capacity())
                            {
                                final ItemStack jug = stack("tfc:ceramic/jug");
                                if (!jug.isEmpty() && PotteryJug.setContent(jug, variant, droplets)) stacks.add(jug);
                            }
                        }
                    }
                }
            }
            else if (object.has("tag"))
            {
                final Identifier id = Identifier.tryParse(text(object, "tag"));
                if (id != null)
                {
                    final var tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, id);
                    BuiltInRegistries.ITEM.get(tag).ifPresent(group -> group.stream()
                        .map(holder -> new ItemStack(holder.value())).forEach(stacks::add));
                }
            }
            else for (String key : List.of("item", "id", "stack", "ingredient", "children"))
            {
                if (object.has(key)) { stacks.addAll(ingredientStacks(object.get(key))); break; }
            }
            if (object.has("count") && object.get("count").isJsonPrimitive() && object.getAsJsonPrimitive("count").isNumber())
            {
                final int count = Math.max(1, object.get("count").getAsInt());
                for (int i = 0; i < stacks.size(); i++) stacks.set(i, stacks.get(i).copyWithCount(count));
            }
        }
        else if (spec.isJsonPrimitive())
        {
            final String value = spec.getAsString();
            if (value.startsWith("#"))
            {
                final Identifier id = Identifier.tryParse(value.substring(1));
                if (id != null) BuiltInRegistries.ITEM.get(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, id))
                    .ifPresent(group -> group.stream().map(holder -> new ItemStack(holder.value())).forEach(stacks::add));
            }
            else
            {
                final ItemStack item = stack(value);
                if (!item.isEmpty()) stacks.add(item);
            }
        }
        return stacks;
    }

    private Figure knapping(List<JsonObject> recipes)
    {
        final List<KnappingEntry> entries = new ArrayList<>();
        for (JsonObject recipe : recipes)
        {
            if (!recipe.has("pattern")) continue;
            final Identifier id = Identifier.tryParse(text(recipe, "knapping_type"));
            final var type = id == null ? null : net.dries007.tfc.fabric.util.data.KnappingType.MANAGER.get(id);
            final List<ItemStack> allowed = ingredientStacks(recipe.get("ingredient"));
            final List<ItemStack> inputs = new ArrayList<>();
            if (type != null)
            {
                type.inputItem().ingredient().items().map(holder -> new ItemStack(holder.value())).forEach(inputs::add);
                if (recipe.has("ingredient")) inputs.removeIf(input -> allowed.stream().noneMatch(other -> ItemStack.isSameItemSameComponents(input, other)));
            }
            if (inputs.isEmpty() && !recipe.has("ingredient") && type != null) inputs.add(type.icon().create());
            if (inputs.isEmpty()) inputs.addAll(allowed);
            if (inputs.isEmpty())
            {
                final ItemStack fallback = stack(switch (text(recipe, "knapping_type"))
                {
                    case "tfc:rock" -> "tfc:rock/loose/granite";
                    case "tfc:fire_clay" -> "tfc:fire_clay";
                    case "tfc:leather" -> "minecraft:leather";
                    case "tfc:goat_horn" -> "tfc:goat_horn";
                    default -> "minecraft:clay_ball";
                });
                if (!fallback.isEmpty()) inputs.add(fallback);
            }
            final List<ItemStack> outputs = ingredientStacks(recipe.get("result"));
            final ItemStack output = outputs.isEmpty() ? ItemStack.EMPTY : outputs.getFirst();
            final boolean hasOff = type != null ? type.hasOffTexture()
                : text(recipe, "knapping_type").equals("tfc:clay") || text(recipe, "knapping_type").equals("tfc:fire_clay")
                    || text(recipe, "knapping_type").equals("tfc:goat_horn");
            for (ItemStack input : inputs) entries.add(new KnappingEntry(recipe, input, output, hasOff));
        }
        return new Figure()
        {
            @Override public void draw(GuiGraphicsExtractor gui, int x, int y, int size)
            {
            if (entries.isEmpty()) return;
            final KnappingEntry entry = entries.get(Math.floorMod(ticks / 20, entries.size()));
            final JsonArray pattern = entry.recipe().getAsJsonArray("pattern");
            final int height = Math.min(5, pattern.size());
            int patternWidth = 0;
            for (JsonElement row : pattern) patternWidth = Math.max(patternWidth, row.getAsString().length());
            final int width = Math.min(5, patternWidth);
            final int offsetX = (5 - width) / 2, offsetY = (5 - height) / 2;
            final boolean outside = !entry.recipe().has("default_on") || entry.recipe().get("default_on").getAsBoolean();
            final String path = BuiltInRegistries.ITEM.getKey(entry.input().getItem()).getPath();
            final Identifier on = LFC.id("textures/gui/knapping/" + path + ".png");
            final Identifier off = LFC.id("textures/gui/knapping/" + path + "_disabled.png");
            final var resources = net.minecraft.client.Minecraft.getInstance().getResourceManager();
            final boolean hasOn = resources.getResource(on).isPresent();
            final boolean hasOff = entry.hasOffTexture() && resources.getResource(off).isPresent();
            final float scale = Math.min(1f, size / 116f);
            final int left = x + Math.round((size - 116 * scale) / 2), top = y;
            gui.pose().pushMatrix();
            gui.pose().translate(left, top);
            gui.pose().scale(scale, scale);
            gui.blit(GuiPipeline.TEXTURED, LFC.id("textures/gui/book/icons.png"), 0, 0, 0, 0, 116, 90, 256, 256);
            for (int row = 0; row < 5; row++) for (int col = 0; col < 5; col++)
            {
                final int py = row - offsetY, px = col - offsetX;
                final boolean within = py >= 0 && py < height && px >= 0 && px < width;
                final String line = within ? pattern.get(py).getAsString() : "";
                final boolean enabled = within ? px < line.length() && line.charAt(px) != ' ' : outside;
                final int xx = 5 + col * 16, yy = 5 + row * 16;
                if (enabled && hasOn || !enabled && hasOff)
                    gui.blit(GuiPipeline.TEXTURED, enabled ? on : off, xx, yy, 0, 0, 16, 16, 16, 16);
                else if (enabled) gui.fill(xx, yy, xx + 16, yy + 16, 0xff625747);
            }
            if (!entry.output().isEmpty()) { gui.item(entry.output(), 95, 37); gui.itemDecorations(font, entry.output(), 95, 37); }
            gui.pose().popMatrix();
            final float mx = (gui.mouseX() - left) / scale, my = (gui.mouseY() - top) / scale;
            if (mx >= 95 && mx < 111 && my >= 37 && my < 53 && !entry.output().isEmpty())
                gui.setTooltipForNextFrame(font, entry.output(), gui.mouseX(), gui.mouseY());

            }

            @Override public boolean fullWidth() { return true; }
            @Override public int textOffset(int size) { return 99; }

            @Override public ItemStack itemAt(int x, int y, int size, double mouseX, double mouseY)
            {
                if (entries.isEmpty()) return ItemStack.EMPTY;
                final KnappingEntry entry = entries.get(Math.floorMod(ticks / 20, entries.size()));
                final float scale = Math.min(1f, size / 116f);
                final float mx = (float) ((mouseX - x - Math.round((size - 116 * scale) / 2)) / scale);
                final float my = (float) ((mouseY - y) / scale);
                if (mx >= 95 && mx < 111 && my >= 37 && my < 53) return entry.output();
                return ItemStack.EMPTY;
            }
        };
    }

}

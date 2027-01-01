/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;

import static net.dries007.tfc.fabric.FieldGuideBook.*;

final class FieldGuideRecipeFigure implements FieldGuidePages.Figure
{
    private record Slot(List<ItemStack> items, JsonElement fluid) {}
    private static final Identifier TEXTURE = LFC.id("textures/gui/book/icons.png");
    private static final Identifier WATER = Identifier.parse("minecraft:block/water_still");
    private static final Identifier MOLTEN = LFC.id("textures/block/molten.png");
    private final Slot[] slots;
    private final Font font;
    private final IntSupplier ticks;
    private final boolean doubleInput;
    private final boolean heatingFluid;
    private final Component annotation;
    private final List<Component> operations;
    private final List<Component> anvilDetails;

    FieldGuideRecipeFigure(JsonObject recipe, Font font, IntSupplier ticks)
    {
        this.font = font;
        this.ticks = ticks;
        final String type = text(recipe, "type");
        final List<Component> steps = new ArrayList<>();
        if (type.equals("tfc:glassworking") && recipe.has("operations"))
        {
            for (JsonElement value : recipe.getAsJsonArray("operations"))
            {
                if (!value.isJsonPrimitive()) continue;
                final String operation = value.getAsString().replace(':', '.').replace('/', '.');
                steps.add(Component.literal((steps.size() + 1) + ". ").append(Component.translatable("glass_operation." + operation))
                    .withStyle(net.minecraft.network.chat.Style.EMPTY.withFont(new net.minecraft.network.chat.FontDescription.Resource(net.minecraft.resources.Identifier.withDefaultNamespace("uniform")))));
            }
        }
        operations = List.copyOf(steps);
        final List<Component> details = new ArrayList<>();
        if (type.equals("tfc:anvil"))
        {
            final int tier = recipe.has("tier") ? recipe.get("tier").getAsInt() : 0;
            details.add(Component.translatable("tfc.tooltip.anvil_tier_required", Component.translatable("tfc.tooltip.tier_" + tier)));
            if (recipe.has("rules") && recipe.get("rules").isJsonArray())
            {
                for (JsonElement value : recipe.getAsJsonArray("rules"))
                {
                    if (!value.isJsonPrimitive()) continue;
                    for (AnvilRule rule : AnvilRule.VALUES)
                        if (rule.getSerializedName().equals(value.getAsString())) { details.add(rule.getDescriptionId()); break; }
                }
            }
        }
        anvilDetails = List.copyOf(details);
        final long duration = recipe.has("duration") ? recipe.get("duration").getAsLong() : 0;
        annotation = type.equals("tfc:heating") && recipe.has("temperature") ? heatTemperature(recipe.get("temperature").getAsFloat(), false)
            : type.equals("tfc:barrel_sealed") && duration > 0 ? FieldGuideBook.duration(duration) : null;
        final JsonElement first = first(recipe, "ingredient", "first_input", "input_item", "batch");
        final JsonElement second = first(recipe, "second_input");
        final JsonElement inFluid = first(recipe, "input_fluid");
        final JsonElement out = type.equals("tfc:scraping") ? first(recipe, "result")
            : first(recipe, "result_item", "output_item", "result");
        final JsonElement outFluid = first(recipe, "result_fluid", "output_fluid");
        heatingFluid = type.equals("tfc:heating") && outFluid != null;
        doubleInput = second != null || inFluid != null || type.equals("tfc:welding") || heatingFluid;
        final Slot input = slot(first, null);
        slots = new Slot[]{input, slot(second, inFluid), output(out, heatingFluid ? null : outFluid, input),
            slot(null, heatingFluid ? outFluid : null)};
    }

    private static JsonElement first(JsonObject json, String... keys)
    {
        for (String key : keys) if (json.has(key)) return json.get(key);
        return null;
    }

    private static Slot output(JsonElement item, JsonElement fluid, Slot input)
    {
        // A dyeing recipe copies the input. Keep its preview on the same cycle as the ingredient.
        final var level = Minecraft.getInstance().level;
        if (item != null && item.isJsonObject() && item.getAsJsonObject().has("modifiers") && level != null)
        {
            final var ops = level.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
            final var output = RecipeOutput.CODEC.parse(ops, item).result();
            if (output.isPresent()) return new Slot(JeiStacks.outputs(output.get(), input.items()), fluid);
        }
        return slot(item, fluid);
    }

    private static Slot slot(JsonElement item, JsonElement fluid)
    {
        final List<ItemStack> stacks = new ArrayList<>(FieldGuidePages.ingredientStacks(item));
        if (item != null && item.isJsonObject() && item.getAsJsonObject().has("count"))
        {
            final int count = Math.max(1, item.getAsJsonObject().get("count").getAsInt());
            for (int i = 0; i < stacks.size(); i++) stacks.set(i, stacks.get(i).copyWithCount(count));
        }
        return new Slot(List.copyOf(stacks), fluid);
    }

    private ItemStack current(Slot slot)
    {
        return slot.items().isEmpty() ? ItemStack.EMPTY : slot.items().get(Math.floorMod(ticks.getAsInt() / 20, slot.items().size()));
    }

    @Override public void draw(GuiGraphicsExtractor gui, int x, int y, int size)
    {
        final float scale = Math.min(1f, size / 98f);
        final int left = x + Math.round((size - 98 * scale) / 2), top = y;
        gui.pose().pushMatrix();
        gui.pose().translate(left, top);
        gui.pose().scale(scale, scale);
        gui.blit(GuiPipeline.TEXTURED, TEXTURE, 0, 0, 0, doubleInput ? 116 : 90, 98, 26, 256, 256);
        final int[] coordinates = {5, 33, 77, 55};
        for (int i = 0; i < slots.length; i++)
        {
            final ItemStack stack = current(slots[i]);
            if (!stack.isEmpty())
            {
                gui.item(stack, coordinates[i], 5);
                gui.itemDecorations(font, stack, coordinates[i], 5);
            }
            else if (slots[i].fluid() != null) fluid(gui, slots[i].fluid(), coordinates[i], 5);
        }
        gui.pose().popMatrix();
        if (annotation != null) gui.text(font, annotation, x + (size - font.width(annotation)) / 2, y + 28, 0xff404040, false);
        int operationY = y + 30;
        for (Component operation : operations)
            for (var line : font.split(operation, size - 5))
            {
                gui.text(font, line, x + 5, operationY, 0xff404040, false);
                operationY += FieldGuidePages.LINE_HEIGHT;
            }
        int detailY = y + 30;
        for (Component detail : anvilDetails)
            for (var line : font.split(detail, size))
            {
                gui.text(font, line, x, detailY, 0xff404040, false);
                detailY += FieldGuidePages.LINE_HEIGHT;
            }
        final int index = slotAt(x, y, size, gui.mouseX(), gui.mouseY());
        if (index >= 0)
        {
            final ItemStack stack = current(slots[index]);
            if (!stack.isEmpty()) gui.setTooltipForNextFrame(font, stack, gui.mouseX(), gui.mouseY());
            else if (slots[index].fluid() != null)
                gui.setTooltipForNextFrame(fluidTooltip(slots[index].fluid()), gui.mouseX(), gui.mouseY());
        }
    }

    @Override public int textOffset(int size)
    {
        if (!anvilDetails.isEmpty())
        {
            int lines = 0;
            for (Component detail : anvilDetails) lines += font.split(detail, size).size();
            return 34 + lines * FieldGuidePages.LINE_HEIGHT;
        }
        if (!operations.isEmpty())
        {
            int lines = 0;
            for (Component operation : operations) lines += font.split(operation, size - 5).size();
            return 35 + lines * FieldGuidePages.LINE_HEIGHT;
        }
        return 45;
    }
    @Override public boolean fullWidth() { return true; }

    @Override public ItemStack itemAt(int x, int y, int size, double mouseX, double mouseY)
    {
        final int index = slotAt(x, y, size, mouseX, mouseY);
        return index < 0 ? ItemStack.EMPTY : current(slots[index]);
    }

    private int slotAt(int x, int y, int size, double mouseX, double mouseY)
    {
        final float scale = Math.min(1f, size / 98f);
        final double mx = (mouseX - x - Math.round((size - 98 * scale) / 2)) / scale;
        final double my = (mouseY - y) / scale;
        if (my < 5 || my >= 21) return -1;
        if (mx >= 5 && mx < 21) return 0;
        if (doubleInput && mx >= 33 && mx < 49) return 1;
        if (heatingFluid && mx >= 55 && mx < 71) return 3;
        return mx >= 77 && mx < 93 ? 2 : -1;
    }

    private List<Fluid> fluids(JsonElement spec)
    {
        final List<Fluid> result = new ArrayList<>();
        if (spec == null || spec.isJsonNull()) return result;
        if (spec.isJsonArray())
        {
            for (JsonElement part : spec.getAsJsonArray()) result.addAll(fluids(part));
        }
        else if (spec.isJsonObject())
        {
            final JsonObject object = spec.getAsJsonObject();
            for (String key : List.of("fluid", "id", "ingredient", "fluids"))
                if (object.has(key)) { result.addAll(fluids(object.get(key))); return result; }
            if (object.has("tag"))
            {
                final Identifier id = Identifier.tryParse(text(object, "tag"));
                if (id != null) BuiltInRegistries.FLUID.get(TagKey.create(Registries.FLUID, id))
                    .ifPresent(group -> group.stream().map(holder -> holder.value()).forEach(result::add));
            }
        }
        else if (spec.isJsonPrimitive())
        {
            final String value = spec.getAsString();
            final Identifier id = Identifier.tryParse(value.startsWith("#") ? value.substring(1) : value);
            if (id != null)
                if (value.startsWith("#")) BuiltInRegistries.FLUID.get(TagKey.create(Registries.FLUID, id))
                    .ifPresent(group -> group.stream().map(holder -> holder.value()).forEach(result::add));
                else BuiltInRegistries.FLUID.getOptional(id).ifPresent(result::add);
        }
        return result;
    }

    private Fluid currentFluid(JsonElement spec)
    {
        final List<Fluid> options = fluids(spec);
        return options.isEmpty() ? null : options.get(Math.floorMod(ticks.getAsInt() / 20, options.size()));
    }

    private Component fluidTooltip(JsonElement spec)
    {
        final Fluid fluid = currentFluid(spec);
        if (fluid == null) return Component.literal(ingredient(spec));
        final Identifier id = BuiltInRegistries.FLUID.getKey(fluid);
        final int amount = spec.isJsonObject() && spec.getAsJsonObject().has("amount") ? spec.getAsJsonObject().get("amount").getAsInt() : 0;
        final String key = id.toLanguageKey("fluid");
        final Component name = !key.equals(net.minecraft.client.resources.language.I18n.get(key))
            ? Component.translatable(key) : PotteryJug.fluidName(fluid);
        return amount > 0 ? Component.empty().append(name).append(" (" + amount + " mB)") : name;
    }

    private void fluid(GuiGraphicsExtractor gui, JsonElement spec, int x, int y)
    {
        final Fluid fluid = currentFluid(spec);
        if (fluid != null)
        {
            final var state = fluid.defaultFluidState();
            final var model = Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(state);
            final Minecraft client = Minecraft.getInstance();
            final var source = model.tintSource();
            int color = source == null ? -1 : client.level != null && client.player != null
                ? source.colorInWorld(state.createLegacyBlock(), client.level, client.player.blockPosition()) : source.color(state.createLegacyBlock());
            if (color == -1 && state.is(net.minecraft.tags.FluidTags.WATER)) color = 0x3f76e4;
            color |= 0xff000000;
            gui.blitSprite(GuiPipeline.TEXTURED, model.stillMaterial().sprite(), x, y, 16, 16, color);
            return;
        }
        final JsonObject object = spec.isJsonObject() ? spec.getAsJsonObject() : new JsonObject();
        final String id = text(object, object.has("fluid") ? "fluid" : "id");
        if (id.startsWith("tfc:metal/")) gui.blit(GuiPipeline.TEXTURED, MOLTEN, x, y, 0, 0, 16, 16, 16, 16);
        else gui.blitSprite(GuiPipeline.TEXTURED, gui.getSprite(new SpriteId(TextureAtlas.LOCATION_BLOCKS, WATER)), x, y, 16, 16, fluidColor(id));
    }

    private static int fluidColor(String id)
    {
        final String name = id.replaceFirst("^[^:]+:", "");
        return switch (name)
        {
            case "salt_water", "water" -> 0xff3f76e4;
            case "spring_water" -> 0xff4ecbd7;
            case "brine" -> 0xffdcd3c9;
            case "curdled_milk", "milk_vinegar", "milk" -> 0xfffffbe8;
            case "limewater" -> 0xffb4b4b4;
            case "lye" -> 0xfffeffde;
            case "olive_oil" -> 0xff6a7537;
            case "olive_oil_water" -> 0xff4a4702;
            case "canola_oil" -> 0xffba8507;
            case "canola_oil_water" -> 0xff9f6b07;
            case "tannin" -> 0xff63594e;
            case "tallow" -> 0xffede9cf;
            case "vinegar" -> 0xffc7c2aa;
            case "beer" -> 0xffc39e37;
            case "cider" -> 0xffb0ae32;
            case "rum" -> 0xff6e0123;
            case "sake" -> 0xffb7d9bc;
            case "vodka" -> 0xffdcdcdc;
            case "whiskey" -> 0xff583719;
            case "corn_whiskey" -> 0xffd9c7b7;
            case "rye_whiskey" -> 0xffc77d51;
            default -> 0xffffffff;
        };
    }
}

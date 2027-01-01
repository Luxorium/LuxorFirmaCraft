/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.packs.resources.ResourceManager;

final class FieldGuideBook
{
    private static final String ROOT = "patchouli_books/field_guide/";
    private static final Pattern MACRO = Pattern.compile("\\$\\(([^)]*)\\)");
    private static final int ACCENT = 0x8e4326;
    private static final int LINK = 0x1f5e55;
    private final ResourceManager resources;
    private final Map<String, Component> settings = new HashMap<>();
    private final Map<String, String> keys = new HashMap<>();
    final List<Chapter> chapters = new ArrayList<>();
    final Map<String, Chapter> entries = new LinkedHashMap<>();
    private Map<Identifier, ItemLink> recipeLinks;

    record Chapter(String id, String name, String category, int order, JsonObject data) {}
    record ItemLink(Chapter chapter, int page) {}

    FieldGuideBook(ResourceManager resources, String language, KeyMapping[] mappings)
    {
        this.resources = resources;
        for (KeyMapping key : mappings)
        {
            keys.put(key.getName(), key.getTranslatedKeyMessage().getString());
        }
        final JsonObject defaults = read(LFC.id("field_guide/config_defaults.json"));
        for (String key : defaults.keySet())
        {
            ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, defaults.get(key)).result()
                .ifPresent(value -> settings.put(key, value));
        }
        final Map<String, Chapter> contents = new HashMap<>();
        load("en_us", contents);
        if (!language.equals("en_us")) load(language, contents);
        contents.values().stream().sorted(Comparator.comparingInt(Chapter::order).thenComparing(Chapter::name)).forEach(chapter -> {
            if (chapter.category().isEmpty()) chapters.add(chapter);
            else entries.put(chapter.id(), chapter);
        });
    }

    private void load(String language, Map<String, Chapter> contents)
    {
        final String base = ROOT + language + "/";
        for (String group : List.of("categories", "entries"))
        {
            final String path = base + group;
            for (Identifier id : resources.listResources(path, key -> key.getNamespace().equals("tfc") && key.getPath().endsWith(".json")).keySet())
            {
                final JsonObject data = read(id);
                if (!data.has("name")) continue;
                final String name = id.getPath().substring(path.length() + 1, id.getPath().length() - 5);
                final String category = text(data, "category").replace("tfc:", "");
                final int order = data.has("sortnum") ? data.get("sortnum").getAsInt() : Integer.MAX_VALUE;
                contents.put(name, new Chapter(name, text(data, "name"), category, order, data));
            }
        }
    }

    private JsonObject read(Identifier id)
    {
        try (Reader reader = resources.openAsReader(id))
        {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
        catch (IOException | RuntimeException e)
        {
            System.getLogger("LuxorFirmaCraft").log(System.Logger.Level.WARNING, "Unable to read field guide resource " + id, e);
            return new JsonObject();
        }
    }

    static String text(JsonObject object, String key)
    {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : "";
    }

    Component format(String input)
    {
        final MutableComponent out = Component.empty();
        final Matcher matcher = MACRO.matcher(input);
        Style style = Style.EMPTY;
        int last = 0;
        while (matcher.find())
        {
            if (last < matcher.start()) out.append(Component.literal(input.substring(last, matcher.start())).setStyle(style));
            last = matcher.end();
            final String token = matcher.group(1);
            final int colon = token.indexOf(':');
            final String value = token.substring(colon + 1);
            switch (colon < 0 ? token : token.substring(0, colon))
            {
                case "" -> style = Style.EMPTY;
                case "br" -> out.append("\n");
                case "br2" -> out.append("\n\n");
                case "li" -> out.append("\n• ");
                case "bold" -> style = style.withBold(true);
                case "italic" -> style = style.withItalic(true);
                case "thing", "item" -> style = style.withColor(ACCENT);
                case "t" -> style = style.withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(Component.literal(value)));
                case "l" -> {
                    final String entry = value.split("#", 2)[0].replaceFirst("^tfc:", "");
                    if (entries.containsKey(entry) || value.startsWith("https://") || value.startsWith("http://"))
                        style = style.withInsertion(value).withUnderlined(true).withColor(LINK);
                }
                case "k" -> out.append(Component.literal(keys.getOrDefault(value, I18n.get(value))).setStyle(style));
                case "cfg" -> {
                    final Component setting = config(value);
                    out.append(setting.copy().setStyle(setting.getStyle().applyTo(style)));
                }
                default -> {
                    if (token.length() == 1)
                    {
                        final var color = net.minecraft.ChatFormatting.getByCode(token.charAt(0));
                        if (color != null) style = style.withColor(color);
                    }
                    else if (token.startsWith("#"))
                    {
                        try { style = style.withColor(Integer.parseInt(token.substring(1), 16)); }
                        catch (NumberFormatException ignored) { }
                    }
                }
            }
        }
        return out.append(Component.literal(input.substring(last)).setStyle(style));
    }

    private Component config(String key)
    {
        if (key.equals("jugCapacity"))
            return Component.translatable("tfc.tooltip.fluid_units", JugConfig.get().jugCapacity());
        if (key.equals("woodenBucketCapacity"))
            return Component.translatable("tfc.tooltip.fluid_units", TFCBucketConfig.get().woodenCapacity());
        if (key.equals("metalBucketCapacity"))
            return Component.translatable("tfc.tooltip.fluid_units", TFCBucketConfig.get().metalCapacity());
        if (key.equals("candleTicks")) return duration(net.dries007.tfc.fabric.config.TFCConfig.CLIENT_SERVER.candleTicks.get());
        if (key.equals("composterTicks")) return duration(net.dries007.tfc.fabric.config.TFCConfig.CLIENT_SERVER.composterTicks.get());
        if (key.equals("jackOLanternTicks")) return duration(net.dries007.tfc.fabric.config.TFCConfig.CLIENT_SERVER.jackOLanternTicks.get());
        if (key.equals("pitKilnTicks")) return duration(PotteryKiln.burnTimeTicks());
        if (key.equals("pitKilnTemperature")) return heatTemperature(PotteryKiln.maxTemperature(), true);
        if (key.equals("pitKilnHeat")) return heat(PotteryKiln.maxTemperature());
        final String trait = switch (key)
        {
            case "traitPreservedModifier" -> "preserved";
            case "traitWoodGrilledModifier" -> "wood_grilled";
            case "traitCharcoalGrilledModifier" -> "charcoal_grilled";
            default -> null;
        };
        if (trait != null)
        {
            final var player = net.minecraft.client.Minecraft.getInstance().player;
            final float modifier = FoodDecayConfig.trait(LFC.id(trait), player == null ? FoodDecayConfig.current() : FoodDecayConfig.forPlayer(player));
            if (modifier == 0) return Component.literal("∞");
            if (Float.isFinite(modifier) && modifier > 0)
            {
                final double factor = 1d / modifier;
                return Component.literal(Math.abs(factor - Math.rint(factor)) < 0.000001 ? Long.toString(Math.round(factor))
                    : String.format(java.util.Locale.ROOT, "%.2f", factor).replaceAll("0+$", ""));
            }
        }
        if (key.startsWith("temperature:") || key.startsWith("heat:"))
        {
            final String number = key.substring(key.indexOf(':') + 1);
            try
            {
                final float value = Float.parseFloat(number);
                if (!Float.isFinite(value)) throw new NumberFormatException(number);
                return key.startsWith("heat:") ? heatTemperature(value, true) : SurvivalInventoryTabs.temperature(value);
            }
            catch (NumberFormatException ignored) { return Component.translatable("tfc.fabric.guide.config", key); }
        }
        if (key.startsWith("climate."))
        {
            final String[] parts = key.split("\\.");
            if (parts.length == 3)
            {
                final var manager = net.dries007.tfc.fabric.util.climate.ClimateRange.MANAGER;
                var range = manager.get(LFC.id("crop/" + parts[1]));
                if (range == null) range = manager.get(LFC.id("plant/" + parts[1] + "_tree"));
                if (range == null) range = manager.get(LFC.id("plant/" + parts[1] + "_bush"));
                if (range != null)
                {
                    if (parts[2].equals("temperature"))
                        return Component.translatable("tfc.field_guide.range",
                            SurvivalInventoryTabs.temperature(range.getMinTemperature(false)),
                            SurvivalInventoryTabs.temperature(range.getMaxTemperature(false)));
                    if (parts[2].equals("hydration"))
                        return Component.translatable("tfc.field_guide.range", range.getMinHydration(false), range.getMaxHydration(false));
                }
            }
        }
        final Component fallback = settings.get(key);
        return fallback == null ? Component.translatable("tfc.fabric.guide.config", key) : fallback;
    }

    static Component duration(long ticks)
    {
        if (ticks <= 0) return Component.translatable("tfc.field_guide.indefinitely");
        final var client = net.minecraft.client.Minecraft.getInstance();
        float rate = 1;
        if (client.level != null)
        {
            final var clock = client.level.clockManager().getInstance(client.level.registryAccess().getOrThrow(net.minecraft.world.clock.WorldClocks.OVERWORLD));
            if (Float.isFinite(clock.rate()) && clock.rate() > 0) rate = clock.rate();
        }
        final int month = client.player == null ? CalendarDate.DEFAULT_MONTH_LENGTH
            : CalendarSystem.clientDate(client.player).map(CalendarDate::daysInMonth).orElse(CalendarDate.DEFAULT_MONTH_LENGTH);
        return SurvivalClient.timeDelta(Math.round(ticks * (double) rate), month);
    }

    static Component heatTemperature(float temperature, boolean numericForColor)
    {
        if (SurvivalHudConfig.heat == SurvivalHudConfig.HeatStyle.COLOR && !numericForColor) return heat(temperature);
        final var style = SurvivalHudConfig.heat;
        final float converted = switch (style)
        {
            case COLOR, CELSIUS -> temperature;
            case FAHRENHEIT -> temperature * 1.8f + 32f;
            case KELVIN -> temperature + 273.15f;
            case RANKINE -> temperature * 1.8f + 491.67f;
        };
        final String unit = style == SurvivalHudConfig.HeatStyle.COLOR ? "celsius" : style.name().toLowerCase(java.util.Locale.ROOT);
        return Component.translatable("tfc.tooltip.temperature_" + unit, String.format(java.util.Locale.ROOT, "%.0f", converted));
    }

    static Component heat(float temperature)
    {
        if (!(temperature > 0)) return Component.empty();
        final float[] bounds = {0, 80, 210, 480, 580, 730, 930, 1100, 1300, 1400, 1500, 1600};
        final String[] names = {"warming", "hot", "very_hot", "faint_red", "dark_red", "bright_red", "orange", "yellow", "yellow_white", "white", "brilliant_white"};
        final net.minecraft.ChatFormatting[] colors = {net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.GRAY,
            net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.DARK_RED, net.minecraft.ChatFormatting.DARK_RED,
            net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.GOLD, net.minecraft.ChatFormatting.YELLOW,
            net.minecraft.ChatFormatting.YELLOW, net.minecraft.ChatFormatting.WHITE, net.minecraft.ChatFormatting.WHITE};
        int index = 0;
        while (index < names.length - 1 && temperature >= bounds[index + 1]) index++;
        final MutableComponent result = Component.translatable("tfc.enum.heat." + names[index]).withStyle(colors[index]);
        if (index < names.length - 1)
            for (int i = 1; i <= 4; i++)
                if (temperature > bounds[index] + i * 0.2f * (bounds[index + 1] - bounds[index])) result.append("\u066D");
        return result;
    }

    ItemLink itemLink(net.minecraft.world.item.ItemStack stack)
    {
        if (stack.isEmpty()) return null;
        Identifier id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        final Identifier model = stack.get(net.minecraft.core.component.DataComponents.ITEM_MODEL);
        if (model != null && model.getNamespace().equals("tfc") && model.getPath().startsWith("field_guide/"))
            id = LFC.id(model.getPath().substring("field_guide/".length()));
        for (Chapter entry : entries.values())
        {
            if (!entry.data().has("extra_recipe_mappings")) continue;
            for (var mapping : entry.data().getAsJsonObject("extra_recipe_mappings").entrySet())
            {
                final String key = mapping.getKey();
                final Identifier match = Identifier.tryParse(key.startsWith("tag:") ? key.substring(4) : key.split("\\[", 2)[0]);
                if (match == null) continue;
                final boolean matches = key.startsWith("tag:")
                    ? stack.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, match))
                    : match.equals(id);
                if (matches && mapping.getValue().isJsonPrimitive()) return new ItemLink(entry, mapping.getValue().getAsInt());
            }
        }
        for (Chapter entry : entries.values())
        {
            final var pages = entry.data().getAsJsonArray("pages");
            for (int i = 0; i < pages.size(); i++)
            {
                final JsonObject page = pages.get(i).getAsJsonObject();
                if (!page.has("link_recipes") || !page.get("link_recipes").getAsBoolean()) continue;
                for (ItemStack candidate : FieldGuidePages.spotlightStacks(text(page, "item")))
                {
                    Identifier match = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(candidate.getItem());
                    final Identifier candidateModel = candidate.get(net.minecraft.core.component.DataComponents.ITEM_MODEL);
                    if (candidateModel != null && candidateModel.getNamespace().equals("tfc") && candidateModel.getPath().startsWith("field_guide/"))
                        match = LFC.id(candidateModel.getPath().substring("field_guide/".length()));
                    if (id.equals(match)) return new ItemLink(entry, i);
                }
            }
        }
        if (recipeLinks == null) buildRecipeLinks();
        return recipeLinks.get(id);
    }

    private void buildRecipeLinks()
    {
        recipeLinks = new HashMap<>();
        for (Chapter entry : entries.values())
        {
            final var pages = entry.data().getAsJsonArray("pages");
            for (int index = 0; index < pages.size(); index++)
            {
                final JsonObject page = pages.get(index).getAsJsonObject();
                final List<String> names = new ArrayList<>();
                for (String key : List.of("recipe", "recipe2")) if (page.has(key)) names.add(text(page, key));
                if (page.has("recipes")) for (JsonElement value : page.getAsJsonArray("recipes"))
                    if (value.isJsonPrimitive()) names.add(value.getAsString());
                for (String name : names)
                {
                    final JsonObject data = recipe(name);
                    for (String key : List.of("result", "result_item", "output_item"))
                    {
                        if (!data.has(key)) continue;
                        for (var result : FieldGuidePages.ingredientStacks(data.get(key)))
                        {
                            Identifier id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(result.getItem());
                            final Identifier model = result.get(net.minecraft.core.component.DataComponents.ITEM_MODEL);
                            if (model != null && model.getNamespace().equals("tfc") && model.getPath().startsWith("field_guide/"))
                                id = LFC.id(model.getPath().substring("field_guide/".length()));
                            recipeLinks.putIfAbsent(id, new ItemLink(entry, index));
                        }
                    }
                }
            }
        }
    }

    JsonObject recipe(String name)
    {
        final Identifier id = Identifier.tryParse(name);
        if (id == null) return new JsonObject();
        final var level = net.minecraft.client.Minecraft.getInstance().level;
        if (level != null)
        {
            for (var holder : level.recipeAccess().getSynchronizedRecipes().recipes())
            {
                if (!holder.id().identifier().equals(id)) continue;
                final var value = holder.value();
                if (value instanceof FirepitHeatingRecipe heating) return heatingRecipe(heating);
                if (!(value instanceof AnvilRecipe || value instanceof WeldingRecipe || value instanceof BarrelMachineRecipe
                    || value instanceof GlassworkingRecipe || value instanceof LoomMachineRecipe || value instanceof PotteryQuernRecipe
                    || value instanceof ScrapingRecipe || value instanceof KnappingRecipe
                    || value instanceof AdvancedShapelessRecipe || value instanceof net.minecraft.world.item.crafting.ShapedRecipe
                    || value instanceof net.minecraft.world.item.crafting.ShapelessRecipe)) break;
                final JsonObject live = encodeRecipe(value, level.registryAccess());
                if (live != null) return live;
                break;
            }
        }
        if (id.getNamespace().equals("minecraft"))
        {
            final var source = net.minecraft.client.Minecraft.getInstance().getVanillaPackResources().fullResources()
                .getResource(net.minecraft.server.packs.PackType.SERVER_DATA, Identifier.withDefaultNamespace("recipe/" + id.getPath() + ".json"));
            if (source == null) return new JsonObject();
            try (var reader = new java.io.InputStreamReader(source.get(), java.nio.charset.StandardCharsets.UTF_8))
            {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
            catch (IOException | RuntimeException e)
            {
                System.getLogger("LuxorFirmaCraft").log(System.Logger.Level.WARNING, "Unable to read vanilla guide recipe " + id, e);
                return new JsonObject();
            }
        }
        if (!id.getNamespace().equals("tfc")) return new JsonObject();
        final Identifier file = LFC.id("field_guide/recipe/" + id.getPath() + ".json");
        return resources.getResource(file).isPresent() ? read(file) : new JsonObject();
    }

    static JsonObject heatingRecipe(FirepitHeatingRecipe recipe)
    {
        final JsonObject json = new JsonObject();
        json.addProperty("type", "tfc:heating");
        json.addProperty("temperature", recipe.temperature());
        final var ingredients = new com.google.gson.JsonArray();
        for (String ingredient : recipe.ingredients())
            ingredients.add(ingredient.startsWith("@json:") ? JsonParser.parseString(ingredient.substring(6)) : new com.google.gson.JsonPrimitive(ingredient));
        json.add("ingredient", ingredients);
        final var output = recipe.output();
        if (!output.item().isBlank())
        {
            final JsonObject item = new JsonObject();
            item.addProperty("id", output.item()); item.addProperty("count", output.count());
            json.add("result_item", item);
        }
        if (!output.fluid().isBlank())
        {
            final JsonObject fluid = new JsonObject();
            fluid.addProperty("id", output.fluid()); fluid.addProperty("amount", output.amount());
            json.add("result_fluid", fluid);
        }
        return json;
    }

    static JsonObject encodeRecipe(net.minecraft.world.item.crafting.Recipe<?> recipe, net.minecraft.core.RegistryAccess registries)
    {
        try
        {
            final var encoded = net.minecraft.world.item.crafting.Recipe.DIRECT_CODEC
                .encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), recipe).result().orElse(null);
            return encoded != null && encoded.isJsonObject() ? encoded.getAsJsonObject() : null;
        }
        catch (RuntimeException error)
        {
            return null;
        }
    }

    static String label(String id)
    {
        final String key = id.replace(':', '.').replace('/', '.');
        for (String type : List.of("item.", "block.", "entity.", "fluid."))
        {
            final String title = I18n.get(type + key);
            if (!title.equals(type + key)) return title;
        }
        return id.substring(id.indexOf(':') + 1).replace('_', ' ').replace("/", " / ");
    }

    static String ingredient(JsonElement element)
    {
        if (element.isJsonArray())
        {
            final List<String> options = new ArrayList<>();
            for (JsonElement child : element.getAsJsonArray()) options.add(ingredient(child));
            return String.join(" / ", options);
        }
        if (element.isJsonPrimitive()) return label(element.getAsString());
        if (!element.isJsonObject()) return "";
        final JsonObject value = element.getAsJsonObject();
        for (String key : List.of("id", "item", "tag", "fluid", "ingredient", "stack", "base"))
        {
            if (!value.has(key)) continue;
            String count = "";
            if (value.has("amount")) count = text(value, "amount") + " mB ";
            else if (value.has("count") && !text(value, "count").equals("1")) count = text(value, "count") + " × ";
            return count + ingredient(value.get(key));
        }
        return "";
    }
}

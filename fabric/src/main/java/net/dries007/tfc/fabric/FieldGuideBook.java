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
import net.minecraft.server.packs.resources.ResourceManager;

final class FieldGuideBook
{
    private static final String ROOT = "patchouli_books/field_guide/";
    private static final Pattern MACRO = Pattern.compile("\\$\\(([^)]*)\\)");
    private static final int ACCENT = 0x8e4326;
    private static final int LINK = 0x1f5e55;
    private final ResourceManager resources;
    private final Map<String, String> settings = new HashMap<>();
    private final Map<String, String> keys = new HashMap<>();
    final List<Chapter> chapters = new ArrayList<>();
    final Map<String, Chapter> entries = new LinkedHashMap<>();

    record Chapter(String id, String name, String category, int order, JsonObject data) {}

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
                .ifPresent(value -> settings.put(key, value.getString()));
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
                case "l" -> {
                    if (entries.containsKey(value.split("#", 2)[0]))
                    {
                        style = style.withInsertion(value).withUnderlined(true).withColor(LINK);
                    }
                }
                case "k" -> out.append(Component.literal(keys.getOrDefault(value, I18n.get(value))).setStyle(style));
                case "cfg" -> {
                    final String setting = value.startsWith("temperature:") || value.startsWith("heat:")
                        ? I18n.get("tfc.tooltip.temperature_celsius", value.substring(value.indexOf(':') + 1))
                        : settings.getOrDefault(value, "—");
                    out.append(Component.literal(setting).setStyle(style));
                }
                default -> { if (token.length() == 1 || token.startsWith("#")) style = style.withColor(ACCENT); }
            }
        }
        return out.append(Component.literal(input.substring(last)).setStyle(style));
    }

    JsonObject recipe(String name)
    {
        final Identifier id = Identifier.tryParse(name);
        if (id == null || !id.getNamespace().equals("tfc")) return new JsonObject();
        final Identifier file = LFC.id("field_guide/recipe/" + id.getPath() + ".json");
        return resources.getResource(file).isPresent() ? read(file) : new JsonObject();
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

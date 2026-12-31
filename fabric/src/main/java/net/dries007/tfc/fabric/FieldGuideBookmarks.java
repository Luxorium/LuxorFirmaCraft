/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

final class FieldGuideBookmarks
{
    record Entry(String chapter, int page) {}
    private static final int LIMIT = 8;
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("tfc-field-guide-bookmarks.json");
    private final List<Entry> entries = new ArrayList<>();

    FieldGuideBookmarks()
    {
        if (!Files.isRegularFile(PATH)) return;
        try (var reader = Files.newBufferedReader(PATH, StandardCharsets.UTF_8))
        {
            final JsonArray saved = JsonParser.parseReader(reader).getAsJsonArray();
            for (var value : saved)
            {
                if (!value.isJsonObject()) continue;
                final JsonObject object = value.getAsJsonObject();
                if (!object.has("entry") || !object.has("page")) continue;
                final String chapter = object.get("entry").getAsString();
                final int page = object.get("page").getAsInt();
                if (!chapter.isBlank() && page >= 0 && entries.size() < LIMIT) entries.add(new Entry(chapter, page));
            }
        }
        catch (IOException | RuntimeException e)
        {
            System.getLogger("LuxorFirmaCraft").log(System.Logger.Level.WARNING, "Unable to read guide bookmarks", e);
        }
    }

    List<Entry> entries() { return List.copyOf(entries); }
    boolean contains(String chapter, int page) { return entries.contains(new Entry(chapter, page)); }
    void toggle(String chapter, int page)
    {
        final Entry entry = new Entry(chapter, page);
        if (!entries.remove(entry))
        {
            if (entries.size() == LIMIT) entries.removeFirst();
            entries.add(entry);
        }
        save();
    }
    void remove(Entry entry) { if (entries.remove(entry)) save(); }

    private void save()
    {
        final JsonArray saved = new JsonArray();
        for (Entry entry : entries)
        {
            final JsonObject object = new JsonObject();
            object.addProperty("entry", entry.chapter());
            object.addProperty("page", entry.page());
            saved.add(object);
        }
        try
        {
            Files.createDirectories(PATH.getParent());
            Files.writeString(PATH, saved.toString(), StandardCharsets.UTF_8);
        }
        catch (IOException e)
        {
            System.getLogger("LuxorFirmaCraft").log(System.Logger.Level.WARNING, "Unable to save guide bookmarks", e);
        }
    }
}

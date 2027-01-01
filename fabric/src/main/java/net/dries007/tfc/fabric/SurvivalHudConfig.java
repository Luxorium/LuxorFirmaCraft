/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.dries007.tfc.config.HealthDisplayStyle;

public final class SurvivalHudConfig
{
    private static boolean tutorialToasts = false;
    private static int effectOffset = 20;
    public static boolean tutorialToasts() { return tutorialToasts; }
    /** Extra room, in pixels, between the inventory and its status effects. */
    public static int effectOffset() { return effectOffset; }

    enum ExperienceLayout { HOVER, BUMP, LEFT_HOTBAR }
    enum FoodExpiryStyle { NONE, EXPIRY, TIME_LEFT, BOTH }
    enum ClimateStyle { CELSIUS, FAHRENHEIT, KELVIN, RANKINE }
    enum HeatStyle { COLOR, CELSIUS, FAHRENHEIT, KELVIN, RANKINE }
    enum TimeDeltaStyle { DAYS, DAYS_MONTHS, DAYS_MONTHS_YEARS }

    static boolean health = true, hunger = true, thirst = true, experience = true, guideTab = true, ink = true, windParticles = true, heatBars = true;
    static boolean guideLinks = true, creativeTabs = true, hoeShiftOnly = false;
    static HealthDisplayStyle healthStyle = HealthDisplayStyle.TFC;
    static ExperienceLayout experienceLayout = ExperienceLayout.HOVER;
    static FoodExpiryStyle foodExpiry = FoodExpiryStyle.BOTH;
    static ClimateStyle climate = ClimateStyle.CELSIUS;
    static HeatStyle heat = HeatStyle.COLOR;
    static TimeDeltaStyle timeDelta = TimeDeltaStyle.DAYS_MONTHS_YEARS;

    static void load()
    {
        final Path path = FabricLoader.getInstance().getConfigDir().resolve("luxorfirmacraft-client.json");
        net.dries007.tfc.fabric.config.TFCConfig.loadClient(path.getParent());
        if (Files.notExists(path))
        {
            final JsonObject defaults = new JsonObject();
            defaults.addProperty("enableHealthBar", health);
            defaults.addProperty("enableHungerBar", hunger);
            defaults.addProperty("enableThirstBar", thirst);
            defaults.addProperty("enableExperienceBar", experience);
            defaults.addProperty("showGuideBookTabInInventory", guideTab);
            defaults.addProperty("enableInkSplatter", ink);
            defaults.addProperty("enableWindParticles", windParticles);
            defaults.addProperty("displayItemHeatBars", heatBars);
            defaults.addProperty("showGuideBookLinksAlways", guideLinks);
            defaults.addProperty("enableTabsInCreative", creativeTabs);
            defaults.addProperty("enableVanillaTutorialToasts", tutorialToasts);
            defaults.addProperty("effectHorizontalAdjustment", effectOffset);
            defaults.addProperty("showHoeOverlaysOnlyWhenShifting", hoeShiftOnly);
            defaults.addProperty("healthDisplayStyle", healthStyle.name());
            defaults.addProperty("disabledExperienceBarStyle", experienceLayout.name());
            defaults.addProperty("foodExpiryTooltipStyle", foodExpiry.name());
            defaults.addProperty("climateTooltipStyle", climate.name());
            defaults.addProperty("heatTooltipStyle", heat.name());
            defaults.addProperty("timeDeltaTooltipStyle", timeDelta.name());
            try
            {
                Files.createDirectories(path.getParent());
                try (var writer = Files.newBufferedWriter(path, java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE_NEW))
                {
                    new GsonBuilder().setPrettyPrinting().create().toJson(defaults, writer);
                }
            }
            catch (IOException e)
            {
                System.getLogger("LuxorFirmaCraft").log(System.Logger.Level.WARNING, "Unable to write client HUD settings", e);
            }
            applyConfig();
            return;
        }
        try (Reader reader = Files.newBufferedReader(path))
        {
            final JsonObject config = JsonParser.parseReader(reader).getAsJsonObject();
            health = bool(config, "enableHealthBar", health);
            hunger = bool(config, "enableHungerBar", hunger);
            thirst = bool(config, "enableThirstBar", thirst);
            experience = bool(config, "enableExperienceBar", experience);
            guideTab = bool(config, "showGuideBookTabInInventory", guideTab);
            ink = bool(config, "enableInkSplatter", ink);
            windParticles = bool(config, "enableWindParticles", windParticles);
            heatBars = bool(config, "displayItemHeatBars", heatBars);
            guideLinks = bool(config, "showGuideBookLinksAlways", guideLinks);
            creativeTabs = bool(config, "enableTabsInCreative", creativeTabs);
            tutorialToasts = bool(config, "enableVanillaTutorialToasts", tutorialToasts);
            if (config.has("effectHorizontalAdjustment")) effectOffset = Math.clamp(config.get("effectHorizontalAdjustment").getAsInt(), -128, 128);
            hoeShiftOnly = bool(config, "showHoeOverlaysOnlyWhenShifting", hoeShiftOnly);
            healthStyle = value(config, "healthDisplayStyle", HealthDisplayStyle.class, healthStyle);
            experienceLayout = value(config, "disabledExperienceBarStyle", ExperienceLayout.class, experienceLayout);
            foodExpiry = value(config, "foodExpiryTooltipStyle", FoodExpiryStyle.class, foodExpiry);
            climate = value(config, "climateTooltipStyle", ClimateStyle.class, climate);
            heat = value(config, "heatTooltipStyle", HeatStyle.class, heat);
            timeDelta = value(config, "timeDeltaTooltipStyle", TimeDeltaStyle.class, timeDelta);
        }
        catch (IOException | RuntimeException e)
        {
            System.getLogger("LuxorFirmaCraft").log(System.Logger.Level.WARNING, "Unable to read client HUD settings " + path, e);
        }
        applyConfig();
    }

    private static void applyConfig()
    {
        var c = net.dries007.tfc.fabric.config.TFCConfig.CLIENT;
        health=c.enableHealthBar.get(); hunger=c.enableHungerBar.get(); thirst=c.enableThirstBar.get(); experience=c.enableExperienceBar.get();
        guideTab=c.showGuideBookTabInInventory.get(); ink=c.enableInkSplatter.get(); windParticles=c.enableWindParticles.get(); heatBars=c.displayItemHeatBars.get();
        guideLinks=c.showGuideBookLinksAlways.get(); creativeTabs=c.enableTabsInCreative.get(); tutorialToasts=c.enableVanillaTutorialToasts.get();
        effectOffset=c.effectHorizontalAdjustment.get(); hoeShiftOnly=c.showHoeOverlaysOnlyWhenShifting.get(); healthStyle=c.healthDisplayStyle.get();
        experienceLayout=ExperienceLayout.valueOf(c.disabledExperienceBarStyle.get().name()); foodExpiry=FoodExpiryStyle.valueOf(c.foodExpiryTooltipStyle.get().name());
        climate=ClimateStyle.valueOf(c.climateTooltipStyle.get().name()); heat=HeatStyle.valueOf(c.heatTooltipStyle.get().name()); timeDelta=TimeDeltaStyle.valueOf(c.timeDeltaTooltipStyle.get().name());
    }

    static void save(String key)
    {
        save();
        final Path directory=FabricLoader.getInstance().getConfigDir();
        try (Reader reader=Files.newBufferedReader(directory.resolve("luxorfirmacraft-client.json"))) {
            var value=JsonParser.parseReader(reader).getAsJsonObject().get(key);
            if (value != null && value.isJsonPrimitive()) net.dries007.tfc.fabric.config.TFCConfig.saveClientDisplayValue(directory,key,value.getAsString());
        } catch (IOException | RuntimeException e) { System.getLogger("LuxorFirmaCraft").log(System.Logger.Level.WARNING,"Unable to save client setting " + key,e); }
    }

    static void save()
    {
        final Path path = FabricLoader.getInstance().getConfigDir().resolve("luxorfirmacraft-client.json");
        try
        {
            final JsonObject object;
            if (Files.exists(path))
            {
                try (Reader reader = Files.newBufferedReader(path)) { object = JsonParser.parseReader(reader).getAsJsonObject(); }
            }
            else object = new JsonObject();
            object.addProperty("enableHealthBar", health);
            object.addProperty("enableHungerBar", hunger);
            object.addProperty("enableThirstBar", thirst);
            object.addProperty("enableExperienceBar", experience);
            object.addProperty("showGuideBookTabInInventory", guideTab);
            object.addProperty("showGuideBookLinksAlways", guideLinks);
            object.addProperty("enableTabsInCreative", creativeTabs);
            object.addProperty("showHoeOverlaysOnlyWhenShifting", hoeShiftOnly);
            object.addProperty("enableInkSplatter", ink);
            object.addProperty("healthDisplayStyle", healthStyle.name());
            object.addProperty("disabledExperienceBarStyle", experienceLayout.name());
            object.addProperty("foodExpiryTooltipStyle", foodExpiry.name());
            object.addProperty("climateTooltipStyle", climate.name());
            object.addProperty("heatTooltipStyle", heat.name());
            object.addProperty("timeDeltaTooltipStyle", timeDelta.name());
            Files.createDirectories(path.getParent());
            final Path temporary = Files.createTempFile(path.getParent(), "tfc-client-settings-", ".json");
            try
            {
                try (var writer = Files.newBufferedWriter(temporary, java.nio.charset.StandardCharsets.UTF_8))
                { new GsonBuilder().setPrettyPrinting().create().toJson(object, writer); }
                try { Files.move(temporary, path, java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
                catch (java.nio.file.AtomicMoveNotSupportedException ignored)
                { Files.move(temporary, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            }
            finally { Files.deleteIfExists(temporary); }
        }
        catch (IOException | RuntimeException e)
        {
            System.getLogger("LuxorFirmaCraft").log(System.Logger.Level.WARNING, "Unable to save client settings " + path, e);
        }
    }

    private static boolean bool(JsonObject object, String key, boolean fallback)
    {
        return object.has(key) && object.get(key).isJsonPrimitive() && object.getAsJsonPrimitive(key).isBoolean()
            ? object.get(key).getAsBoolean() : fallback;
    }

    private static <T extends Enum<T>> T value(JsonObject object, String key, Class<T> type, T fallback)
    {
        try { return object.has(key) ? Enum.valueOf(type, object.get(key).getAsString()) : fallback; }
        catch (IllegalArgumentException | IllegalStateException e) { return fallback; }
    }
}

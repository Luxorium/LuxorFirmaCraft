/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.config;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Server-side survival options, loaded at server startup. */
public record SurvivalConfig(int nutritionWindow, boolean peacefulRecovery, boolean keepNutritionAfterDeath,
                             boolean vanillaMilk, boolean forceGameRules,
                             float passiveExhaustion, float thirstModifier, boolean thirstOverheating,
                             float rainThirst, float naturalRegeneration, float minimumHealth,
                             float defaultHealth, float maximumHealth, int maxIntoxicationTicks,
                             int defaultMonthLength, int defaultCalendarStartDay, int defaultCalendarDayLength,
                             boolean stopTimeWhenEmpty, int foodDecayStackTicks, int oceanWindScale, boolean enableOverburdening)
{
    private static final Logger LOGGER = LoggerFactory.getLogger("tfc-survival-config");
    private static final SurvivalConfig DEFAULT = new SurvivalConfig(80, false, true, false, false, 1f, 5f, true, 5f / 24f, 1f, 0.2f, 0.85f, 3f, 43200, 8, 40, 24, true, 7200, 5000, true);
    private static volatile SurvivalConfig current = DEFAULT;
    private static final String TEMPLATE = """
        # LuxorFirmaCraft server survival settings. Restart the server after changes.
        # Hunger points considered for nutrition. Upstream default: 80; minimum: 1.
        nutritionRotationHungerWindow=80
        # Vanilla-style peaceful health, hunger and thirst recovery. Upstream default: false.
        enablePeacefulDifficultyPassiveRegeneration=false
        # Retain nutrition history after death. Upstream default: true.
        keepNutritionAfterDeath=true
        # Milk clears effects instead of providing dairy nutrition. Upstream default: false.
        enableVanillaDrinkingMilkClearsPotionEffects=false
        # Opt in to disabling natural regeneration, phantoms, patrols and traders at startup.
        # Unlike upstream's true default, this is false to preserve existing world rules.
        enableForcedTFCGameRules=false
        # Upstream player survival modifiers (0 disables the corresponding effect).
        passiveExhaustionMultiplier=1.0
        thirstModifier=5.0
        enableThirstOverheating=true
        thirstGainedFromDrinkingInTheRain=0.20833333333333334
        naturalRegenerationModifier=1.0
        nutritionMinimumHealthModifier=0.2
        nutritionDefaultHealthModifier=0.85
        nutritionMaximumHealthModifier=3.0
        maxIntoxicationTicks=43200
        # Calendar defaults apply only when a world has no saved calendar.
        defaultMonthLength=8
        defaultCalendarStartDay=40
        defaultCalendarDayLength=24
        enableTimeStopWhenServerEmpty=true
        # Food creation-date rounding interval, in player ticks (upstream default: 7200).
        foodDecayStackTicks=7200
        # Distance between prevailing ocean-wind bands.
        oceanWindScale=5000
        # Apply carrying penalties for huge, very heavy items (upstream default: true).
        enableOverburdening=true
        """;

    public static void reset() { current = DEFAULT; }

    public static SurvivalConfig get()
    {
        return current;
    }

    public static void load()
    {
        final Path path = FabricLoader.getInstance().getConfigDir().resolve("tfc-survival.properties");
        final Properties properties = new Properties();
        try
        {
            Files.createDirectories(path.getParent());
            if (Files.notExists(path))
            {
                try { Files.writeString(path, TEMPLATE, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW); }
                catch (java.nio.file.FileAlreadyExistsException ignored) {}
            }
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) { properties.load(reader); }
        }
        catch (IOException e)
        {
            LOGGER.warn("Could not read {}; using survival defaults", path, e);
            current = fromConfig();
            return;
        }
        current = fromConfig();
    }

    static SurvivalConfig fromConfig()
    {
        var c=TFCConfig.SERVER;
        var common=TFCConfig.COMMON;
        return new SurvivalConfig(c.nutritionRotationHungerWindow.get(),c.enablePeacefulDifficultyPassiveRegeneration.get(),c.keepNutritionAfterDeath.get(),
            c.enableVanillaDrinkingMilkClearsPotionEffects.get(),c.enableForcedTFCGameRules.get(),c.passiveExhaustionModifier.get().floatValue(),
            c.thirstModifier.get().floatValue(),c.enableThirstOverheating.get(),c.thirstGainedFromDrinkingInTheRain.get().floatValue(),
            c.naturalRegenerationModifier.get().floatValue(),c.nutritionMinimumHealthModifier.get().floatValue(),c.nutritionDefaultHealthModifier.get().floatValue(),
            c.nutritionMaximumHealthModifier.get().floatValue(),c.maxIntoxicationTicks.get(),common.defaultMonthLength.get(),common.defaultCalendarStartDay.get(),
            common.defaultCalendarDayLength.get(),c.enableTimeStopWhenServerEmpty.get(),c.foodDecayStackTicks.get(),c.oceanWindScale.get(),c.enableOverburdening.get());
    }
    static SurvivalConfig parse(Properties properties)
    {
        return new SurvivalConfig(number(properties, "nutritionRotationHungerWindow", 80),
            flag(properties, "enablePeacefulDifficultyPassiveRegeneration", false),
            flag(properties, "keepNutritionAfterDeath", true),
            flag(properties, "enableVanillaDrinkingMilkClearsPotionEffects", false),
            flag(properties, "enableForcedTFCGameRules", false),
            decimal(properties, "passiveExhaustionMultiplier", 1f, 0f, 100f),
            decimal(properties, "thirstModifier", 5f, 0f, 100f),
            flag(properties, "enableThirstOverheating", true),
            decimal(properties, "thirstGainedFromDrinkingInTheRain", 5f / 24f, 0f, 100f),
            decimal(properties, "naturalRegenerationModifier", 1f, 0f, 100f),
            decimal(properties, "nutritionMinimumHealthModifier", 0.2f, 0.001f, 1000f),
            decimal(properties, "nutritionDefaultHealthModifier", 0.85f, 0.001f, 1000f),
            decimal(properties, "nutritionMaximumHealthModifier", 3f, 0.001f, 1000f),
            number(properties, "maxIntoxicationTicks", 43200, 1000),
            number(properties, "defaultMonthLength", 8, 1, 1000),
            number(properties, "defaultCalendarStartDay", 40, -1),
            number(properties, "defaultCalendarDayLength", 24, 1),
            flag(properties, "enableTimeStopWhenServerEmpty", true),
            number(properties, "foodDecayStackTicks", 7200),
            number(properties, "oceanWindScale", 5000, 128),
            flag(properties, "enableOverburdening", true));
    }

    private static int number(Properties values, String key, int fallback)
    {
        return number(values, key, fallback, 1);
    }

    private static int number(Properties values, String key, int fallback, int minimum)
    {
        return number(values, key, fallback, minimum, Integer.MAX_VALUE);
    }

    private static int number(Properties values, String key, int fallback, int minimum, int maximum)
    {
        final String value = values.getProperty(key);
        if (value == null) return fallback;
        try
        {
            final int parsed = Integer.parseInt(value.trim());
            if (parsed >= minimum && parsed <= maximum) return parsed;
        }
        catch (NumberFormatException ignored) {}
        LOGGER.warn("Invalid {}: {}; using {}", key, value, fallback);
        return fallback;
    }

    private static float decimal(Properties values, String key, float fallback, float minimum, float maximum)
    {
        final String value = values.getProperty(key);
        if (value == null) return fallback;
        try
        {
            final float parsed = Float.parseFloat(value.trim());
            if (Float.isFinite(parsed) && parsed >= minimum && parsed <= maximum) return parsed;
        }
        catch (NumberFormatException ignored) {}
        LOGGER.warn("Invalid {}: {}; using {}", key, value, fallback);
        return fallback;
    }

    private static boolean flag(Properties values, String key, boolean fallback)
    {
        final String value = values.getProperty(key);
        if (value == null) return fallback;
        if (value.trim().equalsIgnoreCase("true")) return true;
        if (value.trim().equalsIgnoreCase("false")) return false;
        LOGGER.warn("Invalid {}: {}; using {}", key, value, fallback);
        return fallback;
    }
}

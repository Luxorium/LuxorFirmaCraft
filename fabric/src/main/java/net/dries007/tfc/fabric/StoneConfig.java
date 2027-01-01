/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Server options for the collapse and landslide systems. */
record StoneConfig(boolean collapsing, boolean landslides, boolean chiselCollapses, boolean explosionCollapsing,
                   float triggerChance, float fakeChance, float propagateChance, float explosionChance, int minRadius, int radiusVariance,
                   boolean mossSpreading, int mossSpreadRate)
{
    private static final Logger LOGGER = LoggerFactory.getLogger("tfc-stone-config");
    private static final StoneConfig DEFAULT = new StoneConfig(true, true, true, true, 0.1f, 0.35f, 0.55f, 0.3f, 3, 16, true, 20);
    private static volatile StoneConfig current = DEFAULT;

    static StoneConfig get() { return current; }

    static void reset() { current=DEFAULT; }
    static void load()
    {
        Path path = FabricLoader.getInstance().getConfigDir().resolve("tfc-stone.properties");
        Properties p = new Properties();
        try
        {
            Files.createDirectories(path.getParent());
            if (Files.notExists(path))
            {
                try { Files.writeString(path, """
                    # Stone physics options; restart the server after changes.
                    enableBlockCollapsing=true
                    enableBlockLandslides=true
                    enableChiselsStartCollapses=true
                    enableExplosionCollapsing=true
                    collapseTriggerChance=0.1
                    collapseFakeTriggerChance=0.35
                    collapsePropagateChance=0.55
                    collapseExplosionPropagateChance=0.3
                    collapseMinRadius=3
                    collapseRadiusVariance=16
                    enableMossyRockSpreading=true
                    mossyRockSpreadRate=20
                    """, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW); }
                catch (java.nio.file.FileAlreadyExistsException ignored) {}
            }
            try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) { p.load(reader); }
        }
        catch (IOException e) { LOGGER.warn("Could not read {}; using stone physics defaults", path, e); current = fromConfig(); return; }
        current = fromConfig();
    }

    static StoneConfig fromConfig()
    {
        var c=net.dries007.tfc.fabric.config.TFCConfig.SERVER;
        return new StoneConfig(c.enableBlockCollapsing.get(),c.enableBlockLandslides.get(),c.enableChiselsStartCollapses.get(),c.enableExplosionCollapsing.get(),
            c.collapseTriggerChance.get().floatValue(),c.collapseFakeTriggerChance.get().floatValue(),c.collapsePropagateChance.get().floatValue(),c.collapseExplosionPropagateChance.get().floatValue(),
            c.collapseMinRadius.get(),c.collapseRadiusVariance.get(),c.enableMossyRockSpreading.get(),c.mossyRockSpreadRate.get());
    }
    private static boolean flag(Properties p, String key, boolean fallback)
    {
        String value = p.getProperty(key);
        return value == null || !(value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false")) ? fallback : Boolean.parseBoolean(value);
    }
    private static float decimal(Properties p, String key, float fallback)
    {
        try { float value = Float.parseFloat(p.getProperty(key)); return Float.isFinite(value) ? Math.max(0f, Math.min(1f, value)) : fallback; }
        catch (RuntimeException e) { return fallback; }
    }
    private static int positiveInteger(Properties p, String key, int fallback)
    {
        try { return Math.max(1, Integer.parseInt(p.getProperty(key))); }
        catch (RuntimeException e) { return fallback; }
    }
    private static int integer(Properties p, String key, int fallback)
    {
        try { return Math.max(1, Math.min(32, Integer.parseInt(p.getProperty(key)))); }
        catch (RuntimeException e) { return fallback; }
    }
}

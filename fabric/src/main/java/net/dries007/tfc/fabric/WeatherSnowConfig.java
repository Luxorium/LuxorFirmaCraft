/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

/** Upstream per-tick snow simulation limits. Existing user files are never overwritten. */
final class WeatherSnowConfig
{
    private static volatile int maxUpdates = 256, maxChunks = 4;
    static void reset() { maxUpdates=256; maxChunks=4; }
    static void register() { ServerLifecycleEvents.SERVER_STARTING.register(server -> load()); }
    static int maxUpdates() { return maxUpdates; }
    static int maxChunks() { return maxChunks; }
    private static void load()
    {
        var path = FabricLoader.getInstance().getConfigDir().resolve("tfc-weather.properties");
        Properties p = new Properties();
        try
        {
            Files.createDirectories(path.getParent());
            if (Files.notExists(path)) try {
                Files.writeString(path, "# Restart the server after changes. TFC upstream defaults shown.\n# Maximum snow or ice changes in a catch-up update (0-256).\nsnowMaxAccumulationOnUpdate=256\n# Maximum stale ticking chunks processed per tick (1-16).\nsnowMaxCatchUpChunksPerTick=4\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
            } catch (FileAlreadyExistsException ignored) {}
            try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) { p.load(reader); }
        }
        catch (IOException e) { LFC.LOGGER.warn("Unable to read TFC weather settings {}; using defaults", path, e); }
        var c=net.dries007.tfc.fabric.config.TFCConfig.SERVER;
        maxUpdates=c.snowMaxAccumulationOnUpdate.get(); maxChunks=c.snowMaxCatchUpChunksPerTick.get();
    }
    private static int number(Properties p, String key, int fallback, int min, int max)
    {
        try { return Math.clamp(Integer.parseInt(p.getProperty(key, Integer.toString(fallback)).trim()), min, max); }
        catch (NumberFormatException e) { LFC.LOGGER.warn("Invalid {} in weather settings; using {}", key, fallback); return fallback; }
    }
    private WeatherSnowConfig() {}
}

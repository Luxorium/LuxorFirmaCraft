/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The firestarter's upstream server-side base probability, before rain and kindling. */
final class FiremakingConfig
{
    private static final Logger LOG = LoggerFactory.getLogger("tfc-firemaking");
    private static volatile double chance = .25, flintChance = .25;
    private static volatile int jackTicks = 108000;
    static double fireStarterChance() { return chance; }
    static double flintAndPyriteChance() { return flintChance; }
    static int jackOLanternTicks() { return jackTicks; }
    static double parseFlint(Properties values)
    {
        String raw=values.getProperty("flintAndPyriteChance"); if(raw==null) return .25;
        try { double result=Double.parseDouble(raw.trim()); if(Double.isFinite(result) && result>=0 && result<=1) return result; }
        catch(NumberFormatException ignored) {}
        LOG.warn("Invalid flintAndPyriteChance: {}; using 0.25",raw); return .25;
    }
    static int parseJack(Properties values)
    {
        String raw=values.getProperty("jackOLanternTicks"); if(raw==null) return 108000;
        try { int result=Integer.parseInt(raw.trim()); if(result>=-1) return result; }
        catch(NumberFormatException ignored) {}
        LOG.warn("Invalid jackOLanternTicks: {}; using 108000",raw); return 108000;
    }
    static void reset() { chance=.25; flintChance=.25; jackTicks=108000; }
    static void register() { ServerLifecycleEvents.SERVER_STARTING.register(server -> load()); }
    static double parse(Properties values)
    {
        String raw = values.getProperty("fireStarterChance");
        if (raw == null) return .25;
        try
        {
            double value = Double.parseDouble(raw.trim());
            if (Double.isFinite(value) && value >= 0 && value <= 1) return value;
        }
        catch (NumberFormatException ignored) {}
        LOG.warn("Invalid fireStarterChance: {}; using 0.25", raw);
        return .25;
    }
    private static void load()
    {
        Path path = FabricLoader.getInstance().getConfigDir().resolve("tfc-firemaking.properties");
        Properties values = new Properties();
        try
        {
            Files.createDirectories(path.getParent());
            if (Files.notExists(path))
            {
                try { Files.writeString(path, "# Firestarter firepit creation probability before rain and kindling; restart after changing.\nfireStarterChance=0.25\nflintAndPyriteChance=0.25\njackOLanternTicks=108000\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW); }
                catch (java.nio.file.FileAlreadyExistsException ignored) {}
            }
            try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) { values.load(reader); }
        }
        catch (IOException exception) { LOG.warn("Could not read {}; using defaults", path, exception); }
        var config = net.dries007.tfc.fabric.config.TFCConfig.SERVER;
        chance = config.fireStarterChance.get(); flintChance = config.flintAndPyriteChance.get(); jackTicks = config.jackOLanternTicks.get();
    }
    private FiremakingConfig() {}
}

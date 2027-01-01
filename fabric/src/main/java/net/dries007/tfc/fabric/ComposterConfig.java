/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;

final class ComposterConfig
{
    private static volatile int ticks=288000;
    private static volatile boolean automation=true;
    static int ticks() { return ticks; }
    static boolean automation() { return automation; }
    static void reset() { ticks=288000; automation=true; }
    static void register()
    {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            var path=FabricLoader.getInstance().getConfigDir().resolve("tfc-composter.properties"); Properties values=new Properties();
            try
            {
                Files.createDirectories(path.getParent());
                if (Files.notExists(path)) try { Files.writeString(path,"# Restart after editing.\ncomposterTicks=288000\ncomposterEnableAutomation=true\n",StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW); }
                catch (java.nio.file.FileAlreadyExistsException ignored) {}
                try (var reader=Files.newBufferedReader(path,StandardCharsets.UTF_8)) { values.load(reader); }
            }
            catch (java.io.IOException error) { LFC.LOGGER.warn("Could not read {}; using defaults",path,error); }
            var config = net.dries007.tfc.fabric.config.TFCConfig.SERVER;
            ticks = config.composterTicks.get();
            automation = config.composterEnableAutomation.get();
        });
    }
    private ComposterConfig() {}
}

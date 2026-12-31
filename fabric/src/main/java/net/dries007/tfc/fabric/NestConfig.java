/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;

final class NestConfig
{
    private static volatile boolean automation=true;
    static boolean automation() { return automation; }
    static void register()
    {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            var path=FabricLoader.getInstance().getConfigDir().resolve("tfc-nest-box.properties"); Properties values=new Properties();
            try
            {
                Files.createDirectories(path.getParent());
                if (Files.notExists(path)) try { Files.writeString(path,"# Restart after editing.\nnestBoxEnableAutomation=true\n",StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW); }
                catch (java.nio.file.FileAlreadyExistsException ignored) {}
                try (var reader=Files.newBufferedReader(path,StandardCharsets.UTF_8)) { values.load(reader); }
            }
            catch (java.io.IOException error) { LFC.LOGGER.warn("Could not read {}; using default",path,error); }
            String enabled=values.getProperty("nestBoxEnableAutomation","true").trim();
            if (!enabled.equalsIgnoreCase("true") && !enabled.equalsIgnoreCase("false")) { automation=true; LFC.LOGGER.warn("Invalid nestBoxEnableAutomation; using true"); }
            else automation=Boolean.parseBoolean(enabled);
        });
    }
    private NestConfig() {}
}

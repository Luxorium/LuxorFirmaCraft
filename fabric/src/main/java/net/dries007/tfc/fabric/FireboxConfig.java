/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

final class FireboxConfig
{
    private static volatile boolean automation=true;
    static boolean automation() { return automation; }
    static boolean parse(Properties values)
    {
        String raw=values.getProperty("fireboxEnableAutomation"); if(raw==null) return true;
        if(raw.trim().equalsIgnoreCase("true")) return true; if(raw.trim().equalsIgnoreCase("false")) return false;
        LoggerFactory.getLogger("tfc-firebox").warn("Invalid fireboxEnableAutomation {}; using true",raw); return true;
    }
    static void reset() { automation=true; }
    static void register()
    {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            var path=FabricLoader.getInstance().getConfigDir().resolve("tfc-firebox.properties"); Properties values=new Properties();
            try
            {
                Files.createDirectories(path.getParent());
                if(Files.notExists(path)) try { Files.writeString(path,"# Firebox automation; restart after editing.\nfireboxEnableAutomation=true\n",StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW); }
                catch(java.nio.file.FileAlreadyExistsException ignored) {}
                try(var reader=Files.newBufferedReader(path,StandardCharsets.UTF_8)) { values.load(reader); }
            }
            catch(IOException e) { LoggerFactory.getLogger("tfc-firebox").warn("Could not read {}; using default",path,e); }
            automation=net.dries007.tfc.fabric.config.TFCConfig.SERVER.fireboxEnableAutomation.get();
        });
    }
    private FireboxConfig() {}
}

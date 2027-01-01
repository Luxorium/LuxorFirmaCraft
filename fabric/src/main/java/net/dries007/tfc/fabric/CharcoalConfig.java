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

final class CharcoalConfig
{
    private static volatile int ticks=18000;
    static int ticks() { return ticks; }
    static int parse(Properties p)
    {
        String raw=p.getProperty("charcoalTicks"); if(raw==null) return 18000;
        try { int value=Integer.parseInt(raw.trim()); if(value>=-1) return value; } catch(NumberFormatException ignored) {}
        LoggerFactory.getLogger("tfc-charcoal").warn("Invalid charcoalTicks {}; using 18000",raw); return 18000;
    }
    static void reset() { ticks=18000; }
    static void register()
    {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            var path=FabricLoader.getInstance().getConfigDir().resolve("tfc-charcoal.properties"); Properties p=new Properties();
            try
            {
                Files.createDirectories(path.getParent());
                if(Files.notExists(path)) try { Files.writeString(path,"# Charcoal pit duration in calendar ticks; restart after editing.\ncharcoalTicks=18000\n",StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW); }
                catch(java.nio.file.FileAlreadyExistsException ignored) {}
                try(var reader=Files.newBufferedReader(path,StandardCharsets.UTF_8)) { p.load(reader); }
            }
            catch(IOException e) { LoggerFactory.getLogger("tfc-charcoal").warn("Could not read {}; using default",path,e); }
            ticks=net.dries007.tfc.fabric.config.TFCConfig.SERVER.charcoalTicks.get();
        });
    }
    private CharcoalConfig() {}
}

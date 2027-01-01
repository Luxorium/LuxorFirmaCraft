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

final class BlastConfig
{
    record Values(int perLevel,int fluidCapacity,int fuelMultiplier,int maxHeight,boolean automation) {}
    static final Values DEFAULT=new Values(4,10000,4,5,true);
    private static volatile Values current=DEFAULT;
    static Values get() { return current; }
    static Values parse(Properties p)
    { return new Values(value(p,"blastFurnaceCapacity",4),value(p,"blastFurnaceFluidCapacity",10000),value(p,"blastFurnaceFuelConsumptionMultiplier",4),value(p,"blastFurnaceMaxChimneyHeight",5),automation(p)); }
    private static boolean automation(Properties p)
    {
        String raw=p.getProperty("blastFurnaceEnableAutomation"); if(raw==null) return true;
        if(raw.trim().equalsIgnoreCase("true")) return true; if(raw.trim().equalsIgnoreCase("false")) return false;
        LoggerFactory.getLogger("tfc-blast-furnace").warn("Invalid blastFurnaceEnableAutomation: {}; using true",raw); return true;
    }
    private static int value(Properties p,String name,int fallback)
    {
        String raw=p.getProperty(name); if(raw==null) return fallback;
        try { int value=Integer.parseInt(raw.trim()); if(value>=1) return value; } catch(NumberFormatException ignored) {}
        LoggerFactory.getLogger("tfc-blast-furnace").warn("Invalid {}: {}; using {}",name,raw,fallback); return fallback;
    }
    static void reset() { current=DEFAULT; }
    static void register()
    {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            var path=FabricLoader.getInstance().getConfigDir().resolve("tfc-blast-furnace.properties"); Properties values=new Properties();
            try
            {
                Files.createDirectories(path.getParent());
                if(Files.notExists(path)) try { Files.writeString(path,"# Blast furnace settings; restart after editing.\nblastFurnaceCapacity=4\nblastFurnaceFluidCapacity=10000\nblastFurnaceFuelConsumptionMultiplier=4\nblastFurnaceMaxChimneyHeight=5\nblastFurnaceEnableAutomation=true\n",StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW); }
                catch(java.nio.file.FileAlreadyExistsException ignored) {}
                try(var reader=Files.newBufferedReader(path,StandardCharsets.UTF_8)) { values.load(reader); }
            }
            catch(IOException e) { LoggerFactory.getLogger("tfc-blast-furnace").warn("Could not read {}; using defaults",path,e); }
            var c=net.dries007.tfc.fabric.config.TFCConfig.SERVER;
            current=new Values(c.blastFurnaceCapacity.get(),c.blastFurnaceFluidCapacity.get(),c.blastFurnaceFuelConsumptionMultiplier.get(),c.blastFurnaceMaxChimneyHeight.get(),c.blastFurnaceEnableAutomation.get());
        });
    }
    private BlastConfig() {}
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

/** Server-side upstream powderkeg settings, read at server start. */
final class PowderKegConfig
{
    private static volatile boolean enabled=true, onlyNatural=false, automation=true;
    private static volatile double strength=1;
    private static volatile int fuse=80;
    static boolean enabled() {return enabled;} static boolean onlyNatural() {return onlyNatural;} static boolean automation() {return automation;}
    static double strength() {return strength;} static int fuse() {return fuse;}
    static void reset() { enabled=true; onlyNatural=false; automation=true; strength=1; fuse=80; }
    static void register() {ServerLifecycleEvents.SERVER_STARTING.register(server->load());}
    private static void load() {
        Path path=FabricLoader.getInstance().getConfigDir().resolve("tfc-powderkeg.properties"); Properties p=new Properties();
        try {
            Files.createDirectories(path.getParent());
            if(Files.notExists(path)) try {Files.writeString(path,"# Restart after changing these powderkeg settings.\npowderKegEnabled=true\npowderKegOnlyBreaksNaturalBlocks=false\npowderKegEnableAutomation=true\npowderKegStrengthModifier=1\npowderKegFuseTime=80\n",java.nio.file.StandardOpenOption.CREATE_NEW);} catch(java.nio.file.FileAlreadyExistsException ignored) {}
            try(var reader=Files.newBufferedReader(path)) {p.load(reader);}
        } catch(Exception ex) {LoggerFactory.getLogger("tfc-powderkeg").warn("Could not read {}; using defaults",path,ex);}
        var c=net.dries007.tfc.fabric.config.TFCConfig.SERVER;
        enabled=c.powderKegEnabled.get(); onlyNatural=c.powderKegOnlyBreaksNaturalBlocks.get(); automation=c.powderKegEnableAutomation.get();
        strength=c.powderKegStrengthModifier.get(); fuse=c.powderKegFuseTime.get();
    }
    private static boolean bool(Properties p,String key,boolean fallback) {String v=p.getProperty(key);return v==null?fallback:v.equalsIgnoreCase("true")?true:v.equalsIgnoreCase("false")?false:fallback;}
    private static double number(Properties p,String key,double fallback,double min,double max) {try {double v=Double.parseDouble(p.getProperty(key,"")); return Double.isFinite(v)&&v>=min&&v<=max?v:fallback;}catch(NumberFormatException ex){return fallback;}}
    private PowderKegConfig() {}
}

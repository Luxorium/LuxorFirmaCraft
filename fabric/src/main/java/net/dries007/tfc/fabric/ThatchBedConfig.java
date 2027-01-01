/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

final class ThatchBedConfig
{
    record Settings(boolean spawn,boolean sleep,boolean storm) {}
    static final Settings DEFAULT=new Settings(true,false,true);
    private static volatile Settings settings=DEFAULT;
    static Settings get() { return settings; }
    static void accept(Settings next) { settings=next; }
    static Settings parse(Properties values)
    { return new Settings(bool(values,"enableThatchBedSpawnSetting",true),bool(values,"enableThatchBedSleeping",false),bool(values,"thatchBedNoSleepInThunderstorms",true)); }
    private static boolean bool(Properties p,String name,boolean fallback)
    { String v=p.getProperty(name); return v==null ? fallback : v.equalsIgnoreCase("true") ? true : v.equalsIgnoreCase("false") ? false : fallback; }
    static void reset() { settings=DEFAULT; }
    static void load()
    {
        Properties p=new Properties(); var file=FabricLoader.getInstance().getConfigDir().resolve("tfc-thatch-bed.properties");
        try { Files.createDirectories(file.getParent()); if(Files.notExists(file)) Files.writeString(file,"# Restart after editing.\nenableThatchBedSpawnSetting=true\nenableThatchBedSleeping=false\nthatchBedNoSleepInThunderstorms=true\n",StandardCharsets.UTF_8); try(var reader=Files.newBufferedReader(file,StandardCharsets.UTF_8)){p.load(reader);} }
        catch(java.io.IOException e) { org.slf4j.LoggerFactory.getLogger("tfc-thatch-bed").warn("Could not load {}",file,e); }
        var c=net.dries007.tfc.fabric.config.TFCConfig.SERVER;
        settings=new Settings(c.enableThatchBedSpawnSetting.get(),c.enableThatchBedSleeping.get(),c.thatchBedNoSleepInThunderstorms.get());
    }
    private ThatchBedConfig() {}
}

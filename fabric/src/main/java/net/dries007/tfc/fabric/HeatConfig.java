/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Server settings for upstream device and item temperature rates. */
final class HeatConfig
{
    private static final Logger LOG = LoggerFactory.getLogger("tfc-heat");
    record Settings(double itemCoolingModifier,double itemHeatingModifier,double deviceHeatingModifier)
    {
        private static final Codec<Double> RATE = Codec.doubleRange(0,Double.MAX_VALUE);
        static final Codec<Settings> CODEC = RecordCodecBuilder.create(i -> i.group(
            RATE.fieldOf("itemCoolingModifier").forGetter(Settings::itemCoolingModifier),
            RATE.fieldOf("itemHeatingModifier").forGetter(Settings::itemHeatingModifier),
            RATE.fieldOf("deviceHeatingModifier").forGetter(Settings::deviceHeatingModifier)
        ).apply(i,Settings::new));
    }
    record Sync(Settings settings) implements CustomPacketPayload
    {
        static final Type<Sync> TYPE = new Type<>(LFC.id("heat_config"));
        static final StreamCodec<RegistryFriendlyByteBuf,Sync> CODEC = ByteBufCodecs.fromCodecWithRegistriesTrusted(Settings.CODEC).map(Sync::new,Sync::settings);
        @Override public Type<Sync> type() { return TYPE; }
    }
    static final Settings DEFAULT = new Settings(.8,1,1);
    private static volatile Settings current=DEFAULT;
    static Settings get() { return current; }
    static void accept(Settings settings) { current=settings; }
    static void reset() { current=DEFAULT; }
    static void register()
    {
        PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE,Sync.CODEC);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> load());
        ServerPlayConnectionEvents.JOIN.register((handler,sender,server) -> ServerPlayNetworking.send(handler.player,new Sync(current)));
    }
    static Settings parse(Properties p)
    { return new Settings(rate(p,"itemCoolingModifier",.8),rate(p,"itemHeatingModifier",1),rate(p,"deviceHeatingModifier",1)); }
    private static double rate(Properties p,String key,double fallback)
    {
        String raw=p.getProperty(key); if(raw==null) return fallback;
        try { double value=Double.parseDouble(raw.trim()); if(Double.isFinite(value) && value>=0) return value; }
        catch(NumberFormatException ignored) {}
        LOG.warn("Invalid {}: {}; using {}",key,raw,fallback); return fallback;
    }
    static Settings fromConfig()
    {
        var config = net.dries007.tfc.fabric.config.TFCConfig.SERVER;
        return new Settings(config.itemCoolingModifier.get(), config.itemHeatingModifier.get(), config.deviceHeatingModifier.get());
    }
    private static void load()
    {
        Path path=FabricLoader.getInstance().getConfigDir().resolve("tfc-heat.properties");
        Properties p=new Properties();
        try
        {
            Files.createDirectories(path.getParent());
            if(Files.notExists(path))
            {
                try { Files.writeString(path,"# Temperature rates; restart server after editing.\nitemCoolingModifier=0.8\nitemHeatingModifier=1.0\ndeviceHeatingModifier=1.0\n",StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW); }
                catch(java.nio.file.FileAlreadyExistsException ignored) {}
            }
            try(var reader=Files.newBufferedReader(path,StandardCharsets.UTF_8)) { p.load(reader); }
        }
        catch(IOException exception) { LOG.warn("Could not read {}; using defaults",path,exception); }
        current = fromConfig();
    }
    private HeatConfig() {}
}

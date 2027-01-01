/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
import org.slf4j.LoggerFactory;

final class KilnConfig
{
    record Settings(int ticks,int temperature)
    {
        static final Codec<Settings> CODEC=RecordCodecBuilder.create(i->i.group(
            Codec.intRange(20,Integer.MAX_VALUE).fieldOf("pitKilnTicks").forGetter(Settings::ticks),
            Codec.intRange(0,Integer.MAX_VALUE).fieldOf("pitKilnTemperature").forGetter(Settings::temperature)
        ).apply(i,Settings::new));
    }
    record Sync(Settings settings) implements CustomPacketPayload
    {
        static final Type<Sync> TYPE=new Type<>(LFC.id("pit_kiln_config"));
        static final StreamCodec<RegistryFriendlyByteBuf,Sync> CODEC=ByteBufCodecs.fromCodecWithRegistriesTrusted(Settings.CODEC).map(Sync::new,Sync::settings);
        @Override public Type<Sync> type() { return TYPE; }
    }
    static final Settings DEFAULT=new Settings(7200,1400);
    private static volatile Settings current=DEFAULT;
    static Settings get() { return current; }
    static void accept(Settings settings) { current=settings; }
    static void reset() { current=DEFAULT; }
    static Settings fromConfig()
    {
        var c = net.dries007.tfc.fabric.config.TFCConfig.SERVER;
        return new Settings(c.pitKilnTicks.get(), c.pitKilnTemperature.get());
    }
    static Settings parse(Properties values) { return new Settings(value(values,"pitKilnTicks",7200,20),value(values,"pitKilnTemperature",1400,0)); }
    private static int value(Properties p,String key,int fallback,int min)
    {
        String raw=p.getProperty(key); if(raw==null) return fallback;
        try { int value=Integer.parseInt(raw.trim()); if(value>=min) return value; } catch(NumberFormatException ignored) {}
        LoggerFactory.getLogger("tfc-pit-kiln").warn("Invalid {}: {}; using {}",key,raw,fallback); return fallback;
    }
    static void register()
    {
        PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE,Sync.CODEC);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> load());
        ServerPlayConnectionEvents.JOIN.register((handler,sender,server) -> ServerPlayNetworking.send(handler.player,new Sync(current)));
    }
    private static void load()
    {
        var path=FabricLoader.getInstance().getConfigDir().resolve("tfc-pit-kiln.properties"); Properties values=new Properties();
        try
        {
            Files.createDirectories(path.getParent());
            if(Files.notExists(path)) try { Files.writeString(path,"# Pit kiln firing duration and peak temperature. Restart after editing.\npitKilnTicks=7200\npitKilnTemperature=1400\n",StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW); }
            catch(java.nio.file.FileAlreadyExistsException ignored) {}
            try(var reader=Files.newBufferedReader(path,StandardCharsets.UTF_8)) { values.load(reader); }
        }
        catch(IOException e) { LoggerFactory.getLogger("tfc-pit-kiln").warn("Could not read {}; using defaults",path,e); }
        current=fromConfig();
    }
    private KilnConfig() {}
}

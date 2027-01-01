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

/** Server-configurable original jug and bottle capacities and post-drink break chances. */
final class JugConfig
{
    private static final Logger LOG = LoggerFactory.getLogger("tfc-jug-config");
    private static final int MAX_CAPACITY = Integer.MAX_VALUE - 2;
    record Settings(int jugCapacity, float jugBreak, int silicaCapacity, float silicaBreak,
                    int hematiticCapacity, float hematiticBreak, int volcanicCapacity, float volcanicBreak,
                    int olivineCapacity, float olivineBreak)
    {
        private static final Codec<Integer> CAPACITY = Codec.intRange(0, MAX_CAPACITY);
        private static final Codec<Float> CHANCE = Codec.floatRange(0f, 1f);
        static final Codec<Settings> CODEC = RecordCodecBuilder.create(i -> i.group(
            CAPACITY.fieldOf("jugCapacity").forGetter(Settings::jugCapacity), CHANCE.fieldOf("jugBreakChance").forGetter(Settings::jugBreak),
            CAPACITY.fieldOf("silicaGlassBottleCapacity").forGetter(Settings::silicaCapacity), CHANCE.fieldOf("silicaGlassBottleBreakChance").forGetter(Settings::silicaBreak),
            CAPACITY.fieldOf("hematiticGlassBottleCapacity").forGetter(Settings::hematiticCapacity), CHANCE.fieldOf("hematiticGlassBottleBreakChance").forGetter(Settings::hematiticBreak),
            CAPACITY.fieldOf("volcanicGlassBottleCapacity").forGetter(Settings::volcanicCapacity), CHANCE.fieldOf("volcanicGlassBottleBreakChance").forGetter(Settings::volcanicBreak),
            CAPACITY.fieldOf("olivineGlassBottleCapacity").forGetter(Settings::olivineCapacity), CHANCE.fieldOf("olivineGlassBottleBreakChance").forGetter(Settings::olivineBreak)
        ).apply(i, Settings::new));
        int bottleCapacity(String name, int fallback)
        {
            return switch (name) {
                case "silica_glass_bottle" -> silicaCapacity; case "hematitic_glass_bottle" -> hematiticCapacity;
                case "volcanic_glass_bottle" -> volcanicCapacity; case "olivine_glass_bottle" -> olivineCapacity;
                default -> fallback;
            };
        }
        float bottleBreak(String name, float fallback)
        {
            return switch (name) {
                case "silica_glass_bottle" -> silicaBreak; case "hematitic_glass_bottle" -> hematiticBreak;
                case "volcanic_glass_bottle" -> volcanicBreak; case "olivine_glass_bottle" -> olivineBreak;
                default -> fallback;
            };
        }
    }
    record Sync(Settings settings) implements CustomPacketPayload
    {
        static final Type<Sync> TYPE = new Type<>(LFC.id("drinking_container_config"));
        static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = ByteBufCodecs.fromCodecWithRegistriesTrusted(Settings.CODEC).map(Sync::new, Sync::settings);
        @Override public Type<Sync> type() { return TYPE; }
    }
    static final Settings DEFAULT = new Settings(100, .02f, 500, .005f, 400, .02f, 400, .04f, 400, .01f);
    private static volatile Settings current = DEFAULT;
    static Settings get() { return current; }
    static void accept(Settings value) { current = value; }
    static void reset() { current = DEFAULT; }
    static void register()
    {
        PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> load());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> ServerPlayNetworking.send(handler.player, new Sync(current)));
    }
    private static void load()
    {
        Path path = FabricLoader.getInstance().getConfigDir().resolve("tfc-drinking-containers.properties");
        Properties values = new Properties();
        try
        {
            Files.createDirectories(path.getParent());
            if (Files.notExists(path))
            {
                String template = """
                    # TFC ceramic jug and glass bottle capacities (mB) and post-drink break chances.
                    # Restart the server after editing. Existing overfull contents are preserved.
                    jugCapacity=100
                    jugBreakChance=0.02
                    silicaGlassBottleCapacity=500
                    silicaGlassBottleBreakChance=0.005
                    hematiticGlassBottleCapacity=400
                    hematiticGlassBottleBreakChance=0.02
                    volcanicGlassBottleCapacity=400
                    volcanicGlassBottleBreakChance=0.04
                    olivineGlassBottleCapacity=400
                    olivineGlassBottleBreakChance=0.01
                    """;
                try { Files.writeString(path, template, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW); }
                catch (java.nio.file.FileAlreadyExistsException ignored) {}
            }
            try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) { values.load(reader); }
        }
        catch (IOException exception) { LOG.warn("Could not read {}; using defaults", path, exception); }
        current = fromConfig();
    }
    static Settings fromConfig()
    {
        var c = net.dries007.tfc.fabric.config.TFCConfig.SERVER;
        return new Settings(c.jugCapacity.get(), c.jugBreakChance.get().floatValue(), c.silicaGlassBottleCapacity.get(), c.silicaGlassBottleBreakChance.get().floatValue(),
            c.hematiticGlassBottleCapacity.get(), c.hematiticGlassBottleBreakChance.get().floatValue(), c.volcanicGlassBottleCapacity.get(), c.volcanicGlassBottleBreakChance.get().floatValue(),
            c.olivineGlassBottleCapacity.get(), c.olivineGlassBottleBreakChance.get().floatValue());
    }
    static Settings parse(Properties values)
    {
        return new Settings(capacity(values, "jugCapacity", 100), chance(values, "jugBreakChance", .02f),
            capacity(values, "silicaGlassBottleCapacity", 500), chance(values, "silicaGlassBottleBreakChance", .005f),
            capacity(values, "hematiticGlassBottleCapacity", 400), chance(values, "hematiticGlassBottleBreakChance", .02f),
            capacity(values, "volcanicGlassBottleCapacity", 400), chance(values, "volcanicGlassBottleBreakChance", .04f),
            capacity(values, "olivineGlassBottleCapacity", 400), chance(values, "olivineGlassBottleBreakChance", .01f));
    }
    private static int capacity(Properties values, String key, int fallback)
    {
        String raw = values.getProperty(key); if (raw == null) return fallback;
        try { int value = Integer.parseInt(raw.trim()); if (value >= 0 && value <= MAX_CAPACITY) return value; }
        catch (NumberFormatException ignored) {}
        LOG.warn("Invalid {}: {}; using {}", key, raw, fallback); return fallback;
    }
    private static float chance(Properties values, String key, float fallback)
    {
        String raw = values.getProperty(key); if (raw == null) return fallback;
        try { float value = Float.parseFloat(raw.trim()); if (Float.isFinite(value) && value >= 0 && value <= 1) return value; }
        catch (NumberFormatException ignored) {}
        LOG.warn("Invalid {}: {}; using {}", key, raw, fallback); return fallback;
    }
    private JugConfig() {}
}

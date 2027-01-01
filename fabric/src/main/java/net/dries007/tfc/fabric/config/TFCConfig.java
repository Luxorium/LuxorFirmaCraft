/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import com.google.gson.JsonParser;

/** Configuration definitions; call the appropriate load method at each side's startup. */
public final class TFCConfig
{
    private static final ConfigBuilder COMMON_BUILDER = new ConfigBuilder();
    private static final ConfigBuilder CLIENT_BUILDER = new ConfigBuilder();
    private static final ConfigBuilder SERVER_BUILDER = new ConfigBuilder();
    private static final ConfigBuilder CLIENT_SERVER_BUILDER = new ConfigBuilder();
    public static final CommonConfig COMMON = new CommonConfig(COMMON_BUILDER);
    public static final ClientConfig CLIENT = new ClientConfig(CLIENT_BUILDER);
    public static final ServerConfig SERVER = new ServerConfig(SERVER_BUILDER);
    public static final ServerConfig CLIENT_SERVER = new ServerConfig(CLIENT_SERVER_BUILDER);

    public static ServerConfig server(net.minecraft.world.level.Level level)
    {
        return level.isClientSide() ? CLIENT_SERVER : SERVER;
    }

    private static final String[] SERVER_FILES = {
        "tfc-dispensers.properties", "tfc-survival.properties", "tfc-heat.properties", "tfc-food-decay.properties", "tfc-stone.properties",
        "tfc-firemaking.properties", "tfc-weather.properties", "tfc-buckets.properties", "tfc-drinking-containers.properties",
        "tfc-pit-kiln.properties", "tfc-candles.properties", "tfc-charcoal.properties", "tfc-blast-furnace.properties", "tfc-thatch-bed.properties",
        "tfc-composter.properties", "tfc-firebox.properties", "tfc-nest-box.properties", "tfc-powderkeg.properties"
    };
    public static void loadCommon(Path directory) { load(directory, "tfc-common.properties", COMMON_BUILDER, new String[] {"tfc-survival.properties"}, false); }
    public static void loadClient(Path directory) { load(directory, "tfc-client.properties", CLIENT_BUILDER, new String[0], true); }
    public static void loadServer(Path directory) { load(directory, "tfc-server.properties", SERVER_BUILDER, SERVER_FILES, false); }
    public static void loadServer(Path directory, Path worldRoot)
    {
        Properties world = new Properties();
        read(worldRoot.resolve("serverconfig").resolve("tfc-server.properties"), world);
        load(directory, "tfc-server.properties", SERVER_BUILDER, SERVER_FILES, false, world);
    }

    public static void saveClientDisplayValue(Path directory, String key, String value)
    {
        String path = "display." + key;
        if (!CLIENT_BUILDER.snapshot().containsKey(path)) throw new IllegalArgumentException("Unknown client setting " + key);
        try {
            Files.createDirectories(directory);
            Files.writeString(directory.resolve("tfc-client.properties"), "\n# Updated in game\n" + path + "=" + value + "\n", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            loadClient(directory);
        } catch (IOException e) { warn(directory.resolve("tfc-client.properties"), e); }
    }
    public static java.util.Map<String, String> serverSnapshot() { return SERVER_BUILDER.snapshot(); }
    public static void acceptServerSnapshot(java.util.Map<String, String> snapshot)
    {
        Properties properties = new Properties();
        properties.putAll(snapshot);
        CLIENT_SERVER_BUILDER.load(properties, new Properties());
    }
    public static void resetClientServer() { CLIENT_SERVER_BUILDER.reset(); }
    public static void resetServer() { SERVER_BUILDER.reset(); }

    private static void load(Path directory, String filename, ConfigBuilder builder, String[] legacyFiles, boolean client)
    {
        load(directory, filename, builder, legacyFiles, client, new Properties());
    }
    private static void load(Path directory, String filename, ConfigBuilder builder, String[] legacyFiles, boolean client, Properties world)
    {
        Properties legacy = new Properties();
        for (String file : legacyFiles) {
            Properties old = new Properties();
            read(directory.resolve(file), old);
            normalizeLegacy(file, old);
            legacy.putAll(old);
        }
        // The Fabric port historically leaves game rules unchanged unless explicitly enabled.
        if (builder == SERVER_BUILDER) legacy.putIfAbsent("enableForcedTFCGameRules", "false");
        if (client) readClient(directory.resolve("luxorfirmacraft-client.json"), legacy);
        Path path = directory.resolve(filename);
        try {
            Files.createDirectories(directory);
            if (Files.notExists(path)) try {
                Files.writeString(path, builder.template(), StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
            } catch (FileAlreadyExistsException ignored) {}
        } catch (IOException e) { warn(path, e); }
        Properties explicit = new Properties();
        read(path, explicit);
        builder.load(explicit, legacy, world);
    }
    private static void normalizeLegacy(String file, Properties values)
    {
        if (file.equals("tfc-candles.properties")) clampInteger(values, "candleTicks", -1, Integer.MAX_VALUE);
        if (file.equals("tfc-composter.properties")) clampInteger(values, "composterTicks", 20, Integer.MAX_VALUE);
        if (file.equals("tfc-weather.properties")) {
            clampInteger(values, "snowMaxAccumulationOnUpdate", 0, 256);
            clampInteger(values, "snowMaxCatchUpChunksPerTick", 1, 16);
        }
        if (file.equals("tfc-stone.properties")) {
            for (String key : new String[] {"collapseTriggerChance", "collapseFakeTriggerChance", "collapsePropagateChance", "collapseExplosionPropagateChance"})
                clampDecimal(values, key);
            clampInteger(values, "collapseMinRadius", 1, 32);
            clampInteger(values, "collapseRadiusVariance", 1, 32);
            clampInteger(values, "mossyRockSpreadRate", 1, Integer.MAX_VALUE);
        }
    }
    private static void clampInteger(Properties values, String key, int min, int max)
    {
        String raw=values.getProperty(key);
        if (raw != null) try { values.setProperty(key, Integer.toString(Math.clamp(Integer.parseInt(raw.trim()),min,max))); }
        catch (NumberFormatException ignored) {}
    }
    private static void clampDecimal(Properties values, String key)
    {
        String raw=values.getProperty(key);
        if (raw != null) try {
            float value=Float.parseFloat(raw.trim());
            if (Float.isFinite(value)) values.setProperty(key, Float.toString(Math.clamp(value,0f,1f)));
        } catch (NumberFormatException ignored) {}
    }
    private static void read(Path path, Properties values)
    {
        if (Files.notExists(path)) return;
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            Properties file = new Properties();
            file.load(reader);
            values.putAll(file);
        } catch (IOException | IllegalArgumentException e) { warn(path, e); }
    }
    private static void readClient(Path path, Properties values)
    {
        if (Files.notExists(path)) return;
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            var object = JsonParser.parseReader(reader).getAsJsonObject();
            object.entrySet().forEach(entry -> {
                if (entry.getValue().isJsonPrimitive()) values.setProperty(entry.getKey(), entry.getValue().getAsString());
            });
        } catch (IOException | RuntimeException e) { warn(path, e); }
    }
    private static void warn(Path path, Exception error)
    { System.getLogger("tfc-config").log(System.Logger.Level.WARNING, "Could not read or create " + path, error); }
    private TFCConfig() {}
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Server food decay settings, sent to each client for matching expiry tooltips. */
final class FoodDecayConfig
{
    private static final String[] KEYS = {"foodDecayModifier", "traitSaltedModifier", "traitBrinedModifier", "traitPickledModifier", "traitPreservedModifier", "traitVinegarModifier", "traitCharcoalGrilledModifier", "traitWoodGrilledModifier", "traitBurntToACrispModifier", "traitWildModifier", "traitCannedModifier"};
    private static final List<Float> DEFAULT = List.of(1f, .5f, 1f, .5f, .5f, .1f, 1.25f, .8f, 2.5f, .5f, 0f);
    private static final AttachmentType<List<Float>> SYNC = AttachmentRegistry.create(LFC.id("food_decay_settings"),
        builder -> builder.syncWith(ByteBufCodecs.FLOAT.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.targetOnly()));
    private static volatile List<Float> current = DEFAULT;
    static void register() { ServerLifecycleEvents.SERVER_STARTING.register(server -> load()); }
    static List<Float> current() { return current; }
    static List<Float> forPlayer(Player player)
    {
        if (!player.level().isClientSide()) return current;
        List<Float> synced = ((AttachmentTarget)player).getAttached(SYNC);
        return synced == null || synced.size() != DEFAULT.size() ? DEFAULT : synced;
    }
    static void sync(ServerPlayer player)
    {
        AttachmentTarget target = (AttachmentTarget)player;
        if (!current.equals(target.getAttached(SYNC))) target.setAttached(SYNC, current);
    }
    static float trait(Identifier id, List<Float> settings)
    {
        if (!id.getNamespace().equals(LFC.MOD_ID)) return Float.NaN;
        return switch (id.getPath()) {
            case "salted" -> settings.get(1); case "brined" -> settings.get(2); case "pickled" -> settings.get(3);
            case "preserved" -> settings.get(4); case "vinegar" -> settings.get(5); case "charcoal_grilled" -> settings.get(6);
            case "wood_grilled" -> settings.get(7); case "burnt_to_a_crisp" -> settings.get(8); case "wild" -> settings.get(9);
            case "canned" -> settings.get(10); default -> Float.NaN;
        };
    }
    private static void load()
    {
        Path path = FabricLoader.getInstance().getConfigDir().resolve("tfc-food-decay.properties");
        Properties properties = new Properties();
        try
        {
            Files.createDirectories(path.getParent());
            if (Files.notExists(path)) try {
                StringBuilder text = new StringBuilder("# Food decay multipliers. Zero prevents decay; restart after changes.\n");
                for (int i = 0; i < KEYS.length; i++) text.append(KEYS[i]).append('=').append(DEFAULT.get(i)).append('\n');
                Files.writeString(path, text, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
            } catch (FileAlreadyExistsException ignored) {}
            try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) { properties.load(reader); }
        }
        catch (IOException e) { LFC.LOGGER.warn("Unable to load food decay settings {}; using defaults", path, e); }
        List<Float> values = new ArrayList<>(DEFAULT.size());
        for (int i = 0; i < KEYS.length; i++)
        {
            String raw = properties.getProperty(KEYS[i]); float value = DEFAULT.get(i);
            if (raw != null) try {
                double parsed = Double.parseDouble(raw.trim());
                if (!Double.isFinite(parsed) || parsed < 0 || (i == 0 && parsed > 1000)) throw new NumberFormatException();
                value = (float) parsed;
            } catch (NumberFormatException e) { LFC.LOGGER.warn("Invalid {}: {}; using {}", KEYS[i], raw, value); }
            values.add(value);
        }
        current = List.copyOf(values);
    }
    private FoodDecayConfig() {}
}

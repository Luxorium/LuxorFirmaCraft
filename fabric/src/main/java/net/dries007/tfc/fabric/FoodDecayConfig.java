/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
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
    private static final AttachmentType<Map<Identifier, Float>> EXTRA_SYNC = AttachmentRegistry.create(LFC.id("food_trait_modifiers"),
        builder -> builder.syncWith(ByteBufCodecs.map(HashMap::new, Identifier.STREAM_CODEC, ByteBufCodecs.FLOAT), AttachmentSyncPredicate.targetOnly()));
    private static volatile List<Float> current = DEFAULT;
    static void reset() { current=DEFAULT; }
    static void register() { ServerLifecycleEvents.SERVER_STARTING.register(server -> load()); }
    static List<Float> current() { return FoodTraits.snapshot(current, FoodTraits.extraValues()); }
    static List<Float> forPlayer(Player player)
    {
        if (!player.level().isClientSide()) return current();
        AttachmentTarget target = (AttachmentTarget) player;
        List<Float> synced = target.getAttached(SYNC);
        Map<Identifier, Float> extras = target.getAttached(EXTRA_SYNC);
        return FoodTraits.snapshot(synced == null || synced.size() != DEFAULT.size() ? DEFAULT : synced,
            extras == null ? Map.of() : extras);
    }
    static void sync(ServerPlayer player)
    {
        AttachmentTarget target = (AttachmentTarget)player;
        if (!current.equals(target.getAttached(SYNC))) target.setAttached(SYNC, current);
        Map<Identifier, Float> extras = FoodTraits.extraValues();
        if (!extras.equals(target.getAttached(EXTRA_SYNC))) target.setAttached(EXTRA_SYNC, extras);
    }
    static float trait(Identifier id, List<Float> settings)
    {
        return FoodTraits.modifier(id, settings);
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
        var c=net.dries007.tfc.fabric.config.TFCConfig.SERVER;
        current=List.of(c.foodDecayModifier.get().floatValue(),c.traitSaltedModifier.get().floatValue(),c.traitBrinedModifier.get().floatValue(),
            c.traitPickledModifier.get().floatValue(),c.traitPreservedModifier.get().floatValue(),c.traitVinegarModifier.get().floatValue(),
            c.traitCharcoalGrilledModifier.get().floatValue(),c.traitWoodGrilledModifier.get().floatValue(),c.traitBurntToACrispModifier.get().floatValue(),
            c.traitWildModifier.get().floatValue(),c.traitCannedModifier.get().floatValue());
    }
    private FoodDecayConfig() {}
}

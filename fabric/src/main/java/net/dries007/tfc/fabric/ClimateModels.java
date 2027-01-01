/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Registry and per-level selection of the two upstream climate model types. */
public final class ClimateModels
{
    public static final ResourceKey<Registry<ClimateModelType<?>>> KEY = ResourceKey.createRegistryKey(LFC.id("climate_model"));
    public static final Registry<ClimateModelType<?>> REGISTRY = FabricRegistryBuilder.create(KEY).attribute(RegistryAttribute.SYNCED).buildAndRegister();
    public static final ClimateModelType<BiomeBased> BIOME_BASED = new ClimateModelType<>(StreamCodec.unit(BiomeBased.INSTANCE));
    public static final ClimateModelType<Overworld> OVERWORLD = new ClimateModelType<>(ByteBufCodecs.FLOAT.map(Overworld::new, Overworld::hemisphereScale));
    /** A callback can replace the default model for a dimension before it is cached. */
    public static final Event<Select> SELECT = EventFactory.createArrayBacked(Select.class, listeners -> (level, current) -> {
        ClimateModel selected = current;
        for (Select listener : listeners) selected = java.util.Objects.requireNonNull(listener.select(level, selected));
        return selected;
    });
    @FunctionalInterface public interface Select { ClimateModel select(ServerLevel level, ClimateModel current); }
    private static final Map<ServerLevel, ClimateModel> MODELS = new IdentityHashMap<>();

    public enum BiomeBased implements ClimateModel
    {
        INSTANCE;
        @Override public ClimateModelType<BiomeBased> type() { return BIOME_BASED; }
        @Override public float averageTemperature(ServerLevel level, BlockPos pos) { return SurvivalClimate.biomeTemperature(level, pos); }
        @Override public float averageRainfall(ServerLevel level, BlockPos pos) { return SurvivalClimate.biomeRainfall(level, pos); }
    }
    public record Overworld(float hemisphereScale) implements ClimateModel
    {
        public Overworld { if (!Float.isFinite(hemisphereScale)) throw new IllegalArgumentException("Invalid climate scale"); }
        @Override public ClimateModelType<Overworld> type() { return OVERWORLD; }
        @Override public float averageTemperature(ServerLevel level, BlockPos pos)
        { return SurvivalClimate.averageTemperature(pos.getY(), Geology.climateAt(level, pos.getX(), pos.getZ()).temperature()); }
        @Override public float temperature(ServerLevel level, BlockPos pos, long ticks, int days)
        { return SurvivalClimate.temperature(level.getSeed(), pos, new CalendarDate(ticks, days),
            Geology.climateAt(level, pos.getX(), pos.getZ()).temperature(), hemisphereScale); }
        @Override public float averageRainfall(ServerLevel level, BlockPos pos) { return Geology.climateAt(level, pos.getX(), pos.getZ()).rainfall(); }
        @Override public float rainfallVariance(ServerLevel level, BlockPos pos) { return Geology.climateAt(level, pos.getX(), pos.getZ()).rainfallVariance(); }
        @Override public float rainfall(ServerLevel level, BlockPos pos, long ticks, int days)
        { long year = 12L * days * CalendarDate.DAY; return SurvivalClimate.seasonalRainfall(averageRainfall(level, pos), rainfallVariance(level, pos), (float) (ticks % year) / year); }
        @Override public net.minecraft.world.phys.Vec2 wind(ServerLevel level, BlockPos pos, long ticks, int days)
        { return SurvivalWeather.regionalWind(level, pos, ticks, days); }
        @Override public float baseGroundwater(ServerLevel level, BlockPos pos) { return SurvivalClimate.regionalBaseGroundwater(level, pos); }
        @Override public float averageGroundwater(ServerLevel level, BlockPos pos)
        { return Math.clamp(baseGroundwater(level, pos) + averageRainfall(level, pos), 0f, 500f); }
        @Override public float groundwater(ServerLevel level, BlockPos pos, long ticks, int days)
        { return Math.clamp(baseGroundwater(level, pos) + rainfall(level, pos, ticks, days), 0f, 1000f); }
    }

    private static final StreamCodec<ByteBuf, ClimateModel> MODEL_CODEC = new StreamCodec<>() {
        @Override public ClimateModel decode(ByteBuf buf) {
            Identifier id = Identifier.STREAM_CODEC.decode(buf);
            ClimateModelType<?> type = REGISTRY.getOptional(id).orElseThrow(() -> new IllegalArgumentException("Unknown climate model " + id));
            return type.codec().decode(buf);
        }
        @SuppressWarnings({"unchecked", "rawtypes"})
        @Override public void encode(ByteBuf buf, ClimateModel model) {
            Identifier id = REGISTRY.getKey(model.type());
            if (id == null) throw new IllegalArgumentException("Unregistered climate model " + model.type());
            Identifier.STREAM_CODEC.encode(buf, id);
            ((StreamCodec) model.type().codec()).encode(buf, model);
        }
    };
    private record Snapshot(Identifier dimension, ClimateModel model)
    {
        private static final StreamCodec<ByteBuf, Snapshot> CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC, Snapshot::dimension, MODEL_CODEC, Snapshot::model, Snapshot::new);
    }
    private static final AttachmentType<Snapshot> DISPLAY = AttachmentRegistry.create(LFC.id("climate_model_display"),
        builder -> builder.syncWith(Snapshot.CODEC, AttachmentSyncPredicate.targetOnly()));
    record Request() implements CustomPacketPayload
    {
        static final Type<Request> TYPE = new Type<>(LFC.id("request_climate_model"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register()
    {
        Registry.register(REGISTRY, LFC.id("biome_based"), BIOME_BASED);
        Registry.register(REGISTRY, LFC.id("overworld"), OVERWORLD);
        PayloadTypeRegistry.serverboundPlay().register(Request.TYPE, StreamCodec.unit(new Request()));
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (request, context) -> refresh(context.player()));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> refresh(handler.player));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, oldLevel, newLevel) -> refresh(player));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> refresh(newPlayer));
        ServerLevelEvents.LOAD.register((server, level) -> get(level));
        ServerLevelEvents.UNLOAD.register((server, level) -> { synchronized (MODELS) { MODELS.remove(level); } });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { synchronized (MODELS) { MODELS.clear(); } });
    }
    public static ClimateModel get(ServerLevel level)
    {
        synchronized (MODELS)
        {
            return MODELS.computeIfAbsent(level, world -> {
                ClimateModel fallback = BiomeBased.INSTANCE;
                if (world.dimension() == Level.OVERWORLD && world.getChunkSource().getGenerator() instanceof TFCChunkGenerator)
                {
                    var region = Geology.region(world);
                    fallback = new Overworld(region.settings == null ? CalendarDate.TEMPERATURE_SCALE : region.settings.temperatureScale());
                }
                ClimateModel result = SELECT.invoker().select(world, fallback);
                if (result instanceof Overworld && !(world.getChunkSource().getGenerator() instanceof TFCChunkGenerator))
                    throw new IllegalStateException("The regional climate model requires a TFC chunk generator");
                if (REGISTRY.getKey(result.type()) == null) throw new IllegalStateException("Unregistered climate model type " + result.type());
                return result;
            });
        }
    }
    /** Returns only a model associated with the player's present dimension. */
    public static Optional<ClimateModel> clientModel(Player player)
    {
        Snapshot snapshot = ((AttachmentTarget) player).getAttached(DISPLAY);
        return snapshot != null && snapshot.dimension().equals(player.level().dimension().identifier()) ? Optional.of(snapshot.model()) : Optional.empty();
    }
    static void refresh(ServerPlayer player)
    {
        ((AttachmentTarget) player).setAttached(DISPLAY, new Snapshot(player.level().dimension().identifier(), get(player.level())));
        SurvivalClimate.sync(player);
    }
    private ClimateModels() {}
}

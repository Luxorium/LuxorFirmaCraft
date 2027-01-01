/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.List;
import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;

/** Registry-backed glassworking actions. Item IDs resolve lazily after item registration. */
public final class GlassOperation
{
    public enum Kind { HAND, TOOL, POWDER, POUR }
    public static final ResourceKey<Registry<GlassOperation>> KEY = ResourceKey.createRegistryKey(LFC.id("glass_operation"));
    public static final Registry<GlassOperation> REGISTRY = FabricRegistryBuilder.create(KEY).attribute(RegistryAttribute.SYNCED).buildAndRegister();
    static final com.mojang.serialization.Codec<Identifier> ID_CODEC = REGISTRY.byNameCodec().xmap(REGISTRY::getKey, GlassOperation::byId);
    static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Identifier> ID_STREAM =
        net.minecraft.network.codec.ByteBufCodecs.registry(KEY).map(REGISTRY::getKey, GlassOperation::byId);
    // Unknown saved operations retain their identifiers when an add-on is absent.
    static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Identifier> SAVED_ID_STREAM =
        net.minecraft.network.codec.StreamCodec.of((buffer, id) -> {
            GlassOperation operation = byId(id);
            buffer.writeBoolean(operation != null);
            if (operation != null) net.minecraft.network.codec.ByteBufCodecs.registry(KEY).encode(buffer, operation);
            else Identifier.STREAM_CODEC.encode(buffer, id);
        }, buffer -> buffer.readBoolean() ? REGISTRY.getKey(net.minecraft.network.codec.ByteBufCodecs.registry(KEY).decode(buffer))
            : Identifier.STREAM_CODEC.decode(buffer));
    private final Kind kind;
    private final List<Identifier> items;
    private final Identifier sound;
    private final float minimumTemperature;

    public GlassOperation(Kind kind, List<Identifier> items, Identifier sound, float minimumTemperature)
    {
        this.kind = java.util.Objects.requireNonNull(kind);
        this.items = List.copyOf(items);
        this.sound = java.util.Objects.requireNonNull(sound);
        if (!Float.isFinite(minimumTemperature)) throw new IllegalArgumentException("Invalid glassworking temperature");
        this.minimumTemperature = minimumTemperature;
    }
    public static GlassOperation register(Identifier id, GlassOperation operation) { return Registry.register(REGISTRY, id, operation); }
    public Identifier id() { return REGISTRY.getKey(this); }
    public Kind kind() { return kind; }
    public List<Identifier> itemIds() { return items; }
    public Identifier sound() { return sound; }
    public float minimumTemperature() { return minimumTemperature; }
    public boolean accepts(ItemStack stack) { return !stack.isEmpty() && items.contains(BuiltInRegistries.ITEM.getKey(stack.getItem())); }
    public static GlassOperation byId(Identifier id) { return id == null ? null : REGISTRY.getOptional(id).orElse(null); }
    public static GlassOperation forItem(ItemStack stack, Kind kind)
    {
        if (stack.isEmpty()) return null;
        for (GlassOperation operation : REGISTRY) if (operation.kind == kind && operation.accepts(stack)) return operation;
        return null;
    }
    static void bootstrap()
    {
        action("blow", Kind.HAND, 480, "blow", "blowpipe_with_glass", "ceramic_blowpipe_with_glass");
        action("roll", Kind.TOOL, 480, "roll", "wool_cloth");
        action("stretch", Kind.HAND, 480, "stretch", "blowpipe_with_glass", "ceramic_blowpipe_with_glass");
        action("pinch", Kind.TOOL, 480, "pinch", "jacks");
        action("flatten", Kind.TOOL, 480, "flatten", "paddle");
        action("saw", Kind.TOOL, 0, "saw", "gem_saw");
        powder("amethyst", "amethyst"); powder("soda_ash", "soda_ash"); powder("sulfur", "sulfur");
        powder("iron", "hematite", "limonite", "magnetite"); powder("ruby", "ruby"); powder("lapis_lazuli", "lapis_lazuli");
        powder("pyrite", "pyrite"); powder("sapphire", "sapphire"); powder("gold", "native_gold"); powder("graphite", "graphite");
        powder("copper", "native_copper", "malachite", "tetrahedrite"); powder("nickel", "garnierite");
        powder("tin", "cassiterite"); powder("silver", "native_silver");
        action("table_pour", Kind.POUR, 480, "", "blowpipe_with_glass", "ceramic_blowpipe_with_glass");
        action("basin_pour", Kind.POUR, 480, "", "blowpipe_with_glass", "ceramic_blowpipe_with_glass");
    }
    private static void powder(String name, String... items)
    {
        register(LFC.id(name), new GlassOperation(Kind.POWDER, java.util.Arrays.stream(items).map(item -> LFC.id("powder/" + item)).toList(), LFC.id("item.glassworking"), 480));
    }
    private static void action(String name, Kind kind, float heat, String sound, String... items)
    {
        register(LFC.id(name), new GlassOperation(kind, java.util.Arrays.stream(items).map(LFC::id).toList(),
            LFC.id("item.glassworking" + (sound.isEmpty() ? "" : "." + sound)), heat));
    }
}

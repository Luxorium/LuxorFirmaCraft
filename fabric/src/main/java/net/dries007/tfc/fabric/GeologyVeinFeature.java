/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Optional;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.dries007.tfc.fabric.world.placement.ClimatePlacement;

/** A separate, reloadable instance of an upstream vein configuration. */
final class GeologyVeinFeature implements Feature
{
    private record Spec(String type, Dynamic<?> config, Optional<Dynamic<?>> climate)
    {
        static final Codec<Spec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("type").forGetter(Spec::type),
            Codec.PASSTHROUGH.fieldOf("config").forGetter(Spec::config),
            Codec.PASSTHROUGH.optionalFieldOf("climate").forGetter(Spec::climate)
        ).apply(instance, Spec::new));
    }

    private static final Codec<GeologyVeinFeature> VALIDATED = Spec.CODEC.comapFlatMap(GeologyVeinFeature::decode, value -> value.spec);
    static final MapCodec<GeologyVeinFeature> CODEC = VALIDATED.fieldOf("vein");
    private final Spec spec;
    private final GeologyVein vein;
    private final ClimatePlacement climate;
    private final boolean fuzzy;

    private GeologyVeinFeature(Spec spec, GeologyVein vein, ClimatePlacement climate, boolean fuzzy)
    { this.spec = spec; this.vein = vein; this.climate = climate; this.fuzzy = fuzzy; }

    private static DataResult<GeologyVeinFeature> decode(Spec spec)
    {
        try
        {
            final boolean pipe = spec.type.equals("tfc:pipe_vein");
            if (!pipe && !spec.type.equals("tfc:cluster_vein") && !spec.type.equals("tfc:disc_vein") && !spec.type.equals("tfc:kaolin_disc_vein"))
                throw new IllegalArgumentException("unknown vein shape " + spec.type);
            final JsonObject config = spec.config.convert(JsonOps.INSTANCE).getValue().getAsJsonObject();
            final int radius = config.get(pipe ? "radius" : "size").getAsInt();
            final int height = spec.type.equals("tfc:cluster_vein") ? radius : config.get("height").getAsInt();
            final int rarity = config.get("rarity").getAsInt(), minY = config.get("min_y").getAsInt(), maxY = config.get("max_y").getAsInt();
            final float density = config.get("density").getAsFloat();
            if (radius < 1 || height < 1 || rarity < 1 || minY > maxY || !Float.isFinite(density) || density < 0f || density > 1f)
                throw new IllegalArgumentException("vein dimensions, rarity, height or density outside safe bounds");
            if (pipe && (config.get("min_skew").getAsInt() > config.get("max_skew").getAsInt()
                || config.get("min_slant").getAsInt() > config.get("max_slant").getAsInt()
                || !Float.isFinite(config.get("sign").getAsFloat()) || config.get("sign").getAsFloat() < 0f || config.get("sign").getAsFloat() > 1f))
                throw new IllegalArgumentException("invalid pipe skew or slant");
            for (var element : config.getAsJsonArray("blocks"))
            {
                final JsonObject rule = element.getAsJsonObject();
                if (rule.getAsJsonArray("with").isEmpty())
                    throw new IllegalArgumentException("invalid vein replacement list size");
                validateWeights(rule.getAsJsonArray("with"));
            }
            if (config.has("indicator"))
            {
                final JsonObject indicator = config.getAsJsonObject("indicator");
                if (indicator.get("underground_rarity").getAsInt() < 1 || indicator.get("underground_count").getAsInt() < 0
                    || indicator.getAsJsonArray("blocks").isEmpty()) throw new IllegalArgumentException("invalid vein indicator");
                validateWeights(indicator.getAsJsonArray("blocks"));
            }
            final JsonObject source = new JsonObject();
            source.addProperty("type", spec.type);
            source.add("config", config);
            ClimatePlacement climate = null;
            boolean fuzzy = false;
            if (spec.climate.isPresent())
            {
                final JsonObject node = spec.climate.get().convert(JsonOps.INSTANCE).getValue().getAsJsonObject();
                final JsonObject wrapper = new JsonObject();
                wrapper.add("climate", node);
                climate = Vegetation.climate(wrapper);
                fuzzy = node.has("fuzzy") && node.get("fuzzy").getAsBoolean();
            }
            return DataResult.success(new GeologyVeinFeature(spec, new GeologyVein(source), climate, fuzzy));
        }
        catch (RuntimeException e) { return DataResult.error(() -> "Invalid vein feature: " + e.getMessage()); }
    }

    private static void validateWeights(com.google.gson.JsonArray entries)
    {
        double total = 0;
        for (var replacement : entries)
        {
            final JsonObject weighted = replacement.getAsJsonObject();
            final double weight = weighted.has("weight") ? weighted.get("weight").getAsDouble() : 1d;
            if (!Double.isFinite(weight) || weight < 0d) throw new IllegalArgumentException("invalid vein weight");
            total += weight;
        }
        if (!Double.isFinite(total) || (entries.size() > 1 && total <= 0d)) throw new IllegalArgumentException("invalid total vein weight");
    }

    static void register() { Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("geology_vein"), CODEC); }
    java.util.Set<net.minecraft.world.level.block.Block> outputBlocks()
    {
        final var blocks = new java.util.HashSet<net.minecraft.world.level.block.Block>();
        final var config = spec.config.convert(JsonOps.INSTANCE).getValue().getAsJsonObject();
        for (var entry : config.getAsJsonArray("blocks"))
            for (var replacement : entry.getAsJsonObject().getAsJsonArray("with"))
                blocks.add(GeologyVein.blockState(replacement.getAsJsonObject().get("block")).getBlock());
        return java.util.Set.copyOf(blocks);
    }
    @Override public MapCodec<GeologyVeinFeature> codec() { return CODEC; }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos)
    {
        if (!(generator instanceof TFCChunkGenerator)) return false;
        if (climate != null && !new Vegetation.Site(level, pos, generator.getSeaLevel()).at(pos).allows(climate, fuzzy, random)) return false;
        final var chunk = level.getChunk(pos);
        if (chunk.getPersistedStatus().isAfter(ChunkStatus.FEATURES)) return false;
        vein.generatePlaced(level, chunk, random, chunk.getPos().getMinBlockX(), chunk.getPos().getMinBlockZ());
        return true;
    }
}

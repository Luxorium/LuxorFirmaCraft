/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.density;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Interval;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.densityfunction.*;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import net.dries007.tfc.fabric.LFC;
import net.dries007.tfc.fabric.LegacyTerrainNoise;
import net.dries007.tfc.fabric.world.noise.Noise3D;

/** The source cave expressions need doubles up to the point of interpolation, including the noise coordinates. */
public record CaveGraph(Dynamic<?> graph, HolderGetter<NormalNoise> noises) implements DensityFunction
{
    static final MapCodec<CaveGraph> CODEC = RecordCodecBuilder.<CaveGraph>mapCodec(instance -> instance.group(
        Codec.PASSTHROUGH.fieldOf("graph").forGetter(CaveGraph::graph),
        RegistryOps.retrieveGetter(Registries.NOISE)
    ).apply(instance, CaveGraph::new)).validate(CaveGraph::validate);

    private DataResult<CaveGraph> validate()
    {
        try
        {
            // Walk the expression during data pack loading, before a world or noise seed is needed.
            bind(graph.convert(JsonOps.INSTANCE).getValue(), key -> {
                noises.getOrThrow(key);
                return (x, y, z) -> 0;
            });
            return DataResult.success(this);
        }
        catch (RuntimeException e)
        {
            return DataResult.error(() -> "Invalid TFC cave graph (" + e.getMessage() + ")");
        }
    }

    /** Bound once per generator. The factory and cached functions belong to this world. */
    public static final class Resolver
    {
        private final HolderGetter<DensityFunction> functions;
        private final HolderGetter<NormalNoise> noises;
        private final PositionalRandomFactory factory;
        private final NoiseGeneratorSettings settings;
        private final long seed;
        private final Map<ResourceKey<NormalNoise>, Noise3D> cache = new HashMap<>();
        private RandomState nativeState;

        public Resolver(long seed, PositionalRandomFactory factory, HolderGetter<NormalNoise> noises,
            HolderGetter<DensityFunction> functions, NoiseGeneratorSettings settings)
        {
            this.seed = seed;
            this.factory = factory;
            this.noises = noises;
            this.functions = functions;
            this.settings = settings;
        }

        public Noise3D resolve(String path, String fallback)
        {
            // The two-argument NoiseSampler is also used by off-world terrain tools.
            final DensityFunction function = functions == null ? null :
                functions.getOrThrow(ResourceKey.create(Registries.DENSITY_FUNCTION, LFC.id(path))).value();
            if (function == null || function instanceof CaveGraph)
            {
                final JsonElement root = function == null ? com.google.gson.JsonParser.parseString(fallback)
                    : ((CaveGraph) function).graph.convert(JsonOps.INSTANCE).getValue();
                return bind(root, key -> cache.computeIfAbsent(key, k -> LegacyTerrainNoise.create(noises, factory, k)));
            }
            if (nativeState == null)
            {
                final var shape = settings.noiseSettings();
                nativeState = new RandomState(noises, seed, false, settings.noiseRouter(),
                    new VerticalAnchor.Context(shape.minY(), shape.height(), settings.seaLevel()));
            }
            final var sampler = nativeState.getSampler(function);
            return (x, y, z) -> sampler.sampleValue(SamplerContext.EMPTY_UNCACHED, (int) x, (int) y, (int) z);
        }
    }

    @Override public DensitySampler compileSampler(CompileContext context)
    {
        final Noise3D bound = bind(graph.convert(JsonOps.INSTANCE).getValue(),
            key -> context.createNoiseSampler(noises.getOrThrow(key))::get);
        return new DensitySampler()
        {
            @Override public float sampleValue(SamplerContext sampleContext, int x, int y, int z) { return (float) bound.noise(x, y, z); }
            @Override public void sampleVolume(SamplerContext sampleContext, DensityBuffer buffer, DensityVolume volume)
            {
                DensitySampler.sampleVolumeNaive(sampleContext, buffer, volume, this);
            }
        };
    }

    private static ResourceKey<NormalNoise> noise(JsonObject node, String field)
    {
        return ResourceKey.create(Registries.NOISE, Identifier.parse(node.get(field).getAsString()));
    }

    private static double number(JsonObject node, String name)
    {
        final double value = node.get(name).getAsDouble();
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite cave graph parameter " + name);
        return value;
    }

    private static Noise3D bind(JsonElement element, Function<ResourceKey<NormalNoise>, Noise3D> noises)
    {
        if (element.isJsonPrimitive())
        {
            if ("minecraft:y".equals(element.getAsString())) return (x, y, z) -> y;
            final double value = element.getAsDouble();
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite cave graph constant");
            return (x, y, z) -> value;
        }
        final JsonObject node = element.getAsJsonObject();
        final String type = node.get("type").getAsString();
        return switch (type)
        {
            case "minecraft:noise" -> {
                final Noise3D noise = noises.apply(noise(node, "noise"));
                final double xz = number(node, "xz_scale"), sy = number(node, "y_scale");
                yield (x, y, z) -> noise.noise(x * xz, y * sy, z * xz);
            }
            case "minecraft:add", "minecraft:mul", "minecraft:min", "minecraft:max" -> {
                final Noise3D a = bind(node.get("argument1"), noises), b = bind(node.get("argument2"), noises);
                yield switch (type)
                {
                    case "minecraft:add" -> (x, y, z) -> a.noise(x, y, z) + b.noise(x, y, z);
                    case "minecraft:mul" -> (x, y, z) -> a.noise(x, y, z) * b.noise(x, y, z);
                    case "minecraft:min" -> (x, y, z) -> Math.min(a.noise(x, y, z), b.noise(x, y, z));
                    default -> (x, y, z) -> Math.max(a.noise(x, y, z), b.noise(x, y, z));
                };
            }
            case "minecraft:square" -> {
                final Noise3D input = bind(node.get("argument"), noises);
                yield (x, y, z) -> {
                    final double value = input.noise(x, y, z);
                    return value * value;
                };
            }
            case "minecraft:abs" -> {
                final Noise3D input = bind(node.get("argument"), noises);
                yield (x, y, z) -> Math.abs(input.noise(x, y, z));
            }
            case "minecraft:clamp" -> {
                final Noise3D input = bind(node.get("input"), noises);
                final double low = number(node, "min"), high = number(node, "max");
                if (low > high) throw new IllegalArgumentException("Inverted clamp bounds");
                yield (x, y, z) -> Math.clamp(input.noise(x, y, z), low, high);
            }
            case "minecraft:y_clamped_gradient" -> {
                final double a = number(node, "from_y"), b = number(node, "to_y");
                final double start = number(node, "from_value"), end = number(node, "to_value");
                if (a == b) throw new IllegalArgumentException("Empty gradient");
                yield (x, y, z) -> Mth.clampedMap(y, a, b, start, end);
            }
            case "minecraft:cache_once" -> bind(node.get("argument"), noises);
            case "minecraft:range_choice" -> {
                final Noise3D input = bind(node.get("input"), noises);
                final Noise3D inside = bind(node.get("when_in_range"), noises), outside = bind(node.get("when_out_of_range"), noises);
                final double low = number(node, "min_inclusive"), high = number(node, "max_exclusive");
                yield (x, y, z) -> {
                    final double t = input.noise(x, y, z);
                    return (t >= low && t < high ? inside : outside).noise(x, y, z);
                };
            }
            case "tfc:spaghetti2d" -> new net.dries007.tfc.fabric.world.density.Spaghetti2D(
                bind(node.get("rarity"), noises), bind(node.get("thickness"), noises),
                bind(node.get("elevation"), noises), noises.apply(noise(node, "noise")));
            case "tfc:spaghetti3d" -> new net.dries007.tfc.fabric.world.density.Spaghetti3D(
                bind(node.get("rarity"), noises), bind(node.get("thickness"), noises),
                noises.apply(noise(node, "noise1")), noises.apply(noise(node, "noise2")));
            default -> throw new IllegalArgumentException("Unsupported TFC cave graph node " + type);
        };
    }

    @Override public DensityFunction rewriteChildren(DfRewriteRule rule) { return this; }
    @Override public Interval range() { return Interval.INFINITE; }
    @Override public int domainAxes() { return ALL_AXES; }
    @Override public MapCodec<CaveGraph> codec() { return CODEC; }
}

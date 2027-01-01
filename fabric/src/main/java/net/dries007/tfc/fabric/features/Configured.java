/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import java.util.stream.Stream;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;

/** One TFC feature with its settings, in the form the game now uses. */
public record Configured<C extends FeatureConfiguration>(Type<C> type, C config) implements net.minecraft.world.level.levelgen.feature.Feature
{
    /** Reads the current flat form, and the older one which keeps the settings under "config". */
    public static final class Type<C extends FeatureConfiguration> extends MapCodec<Configured<C>>
    {
        private final Feature<C> feature;
        private final Codec<C> codec;
        private final MapCodec<C> flat;

        Type(Feature<C> feature, Codec<C> codec)
        {
            this.feature = feature;
            this.codec = codec;
            this.flat = MapCodec.assumeMapUnsafe(codec);
        }

        @Override
        public <T> DataResult<Configured<C>> decode(DynamicOps<T> ops, MapLike<T> input)
        {
            final T nested = input.get("config");
            return (nested != null ? codec.parse(ops, nested) : flat.decode(ops, input)).map(config -> new Configured<>(this, config));
        }

        @Override
        public <T> RecordBuilder<T> encode(Configured<C> input, DynamicOps<T> ops, RecordBuilder<T> prefix) { return flat.encode(input.config, ops, prefix); }

        @Override
        public <T> Stream<T> keys(DynamicOps<T> ops) { return Stream.concat(Stream.of(ops.createString("config")), flat.keys(ops)); }
    }

    static <C extends FeatureConfiguration> void register(String name, java.util.function.Function<Codec<C>, ? extends Feature<C>> factory, Codec<C> codec)
    {
        Registry.register(BuiltInRegistries.FEATURE_TYPE, Identifier.fromNamespaceAndPath("tfc", name), new Type<>(factory.apply(codec), codec));
    }

    @Override public MapCodec<Configured<C>> codec() { return type; }
    @Override public Stream<Holder<net.minecraft.world.level.levelgen.feature.Feature>> getSubFeatures() { return config.features(); }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin)
    {
        return level.ensureCanWrite(origin) && type.feature.place(new FeaturePlaceContext<>(level, generator, random, origin, config));
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import java.util.Map;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.placement.FeaturePlacer;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.FluidState;

/** Block properties by name, so that these features also work with the blocks of other mods. */
public final class Support
{
    /** The older form of a fluid state, next to the current one. */
    static final Codec<FluidState> FLUID_STATE = Codec.either(FluidState.CODEC, RecordCodecBuilder.<Pair>create(i -> i.group(
        Identifier.CODEC.fieldOf("Name").forGetter(Pair::name),
        Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("Properties", Map.of()).forGetter(Pair::properties)
    ).apply(i, Pair::new))).flatXmap(either -> either.map(DataResult::success, Pair::state), state -> DataResult.success(Either.left(state)));

    private record Pair(Identifier name, Map<String, String> properties)
    {
        DataResult<FluidState> state()
        {
            return BuiltInRegistries.FLUID.getOptional(name).map(fluid -> {
                FluidState state = fluid.defaultFluidState();
                for (var entry : properties.entrySet())
                {
                    for (Property<?> property : state.getProperties())
                        if (property.getName().equals(entry.getKey())) state = set(state, property, entry.getValue());
                }
                return DataResult.success(state);
            }).orElseGet(() -> DataResult.error(() -> "Unknown fluid " + name));
        }
    }

    static boolean has(Block block, String... names)
    {
        for (String name : names) if (block.getStateDefinition().getProperty(name) == null) return false;
        return true;
    }

    /** Leaves the state alone when it does not have the property or the value. */
    public static BlockState with(BlockState state, String name, Object value)
    {
        final Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
        return property == null ? state : set(state, property, value instanceof StringRepresentable named ? named.getSerializedName() : value.toString());
    }

    @SuppressWarnings("unchecked")
    private static <S extends StateHolder<?, S>, T extends Comparable<T>> S set(S state, Property<T> property, String value)
    {
        return property.getValue(value).map(v -> (S) state.setValue(property, v)).orElse(state);
    }

    /** Nested features check the biome against themselves. */
    static boolean placeWithBiomeCheck(PlacedFeature feature, WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos)
    {
        return new FeaturePlacer(level, generator).placeWithBiomeCheck(feature, random, pos);
    }

    private Support() {}
}

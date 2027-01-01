/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.JsonOps;
import com.google.gson.JsonObject;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicateType;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** Registry codecs adapted from TFC's world/blockpredicate and world/stateprovider packages. */
final class WorldgenPredicates
{
    // 1.21 datapacks use Name/Properties; 26.4 uses the native block-state form.
    private record LegacyState(Identifier name, Map<String, String> properties)
    {
        static final Codec<LegacyState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Identifier.CODEC.fieldOf("Name").forGetter(LegacyState::name),
            Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("Properties", Map.of()).forGetter(LegacyState::properties)
        ).apply(i, LegacyState::new));

        DataResult<BlockState> state()
        {
            var block = BuiltInRegistries.BLOCK.getOptional(name);
            if (block.isEmpty()) return DataResult.error(() -> "Unknown block " + name);
            BlockState state = block.get().defaultBlockState();
            for (var entry : properties.entrySet())
            {
                Property<?> property = block.get().getStateDefinition().getProperty(entry.getKey());
                if (property == null) continue; // Ignored by the game's own form too
                state = with(state, property, entry.getValue());
                if (state == null) return DataResult.error(() -> "Invalid value " + entry.getValue() + " for " + entry.getKey());
            }
            return DataResult.success(state);
        }
    }

    static final Codec<BlockState> STATE = Codec.either(BlockState.CODEC, LegacyState.CODEC).flatXmap(
        e -> e.map(DataResult::success, LegacyState::state), state -> DataResult.success(Either.left(state)));

    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value)
    {
        return property.getValue(value).map(v -> state.setValue(property, v)).orElse(null);
    }

    static BlockPredicate predicate(JsonObject data)
    {
        final JsonObject converted = data.deepCopy();
        if (converted.has("state"))
            converted.add("state", BlockState.CODEC.encodeStart(JsonOps.INSTANCE, GeologyVein.blockState(converted.get("state"))).getOrThrow());
        return BlockPredicate.CODEC.parse(JsonOps.INSTANCE, converted).getOrThrow();
    }

    static BlockPredicate predicate(JsonObject data, BlockState state)
    {
        final JsonObject converted = data.deepCopy();
        converted.add("state", BlockState.CODEC.encodeStart(JsonOps.INSTANCE, state).getOrThrow());
        return BlockPredicate.CODEC.parse(JsonOps.INSTANCE, converted).getOrThrow();
    }

    static BlockStateProvider provider(JsonObject data, BlockState state)
    {
        final JsonObject converted = data.deepCopy();
        converted.add("state", BlockState.CODEC.encodeStart(JsonOps.INSTANCE, state).getOrThrow());
        return BlockStateProvider.TYPED_CODEC.parse(JsonOps.INSTANCE, converted).getOrThrow();
    }

    private static final BlockPredicateType<AirOrEmpty> AIR = () -> AirOrEmpty.CODEC;
    private static final BlockPredicateType<Replaceable> REPLACEABLE = () -> Replaceable.CODEC;
    private static final BlockPredicateType<DryReplaceable> DRY = () -> DryReplaceable.CODEC;
    private static final BlockPredicateType<WouldSurvive> SURVIVE = () -> WouldSurvive.CODEC;

    static void register()
    {
        Registry.register(BuiltInRegistries.BLOCK_PREDICATE_TYPE, LFC.id("air_or_empty_fluid"), AIR);
        Registry.register(BuiltInRegistries.BLOCK_PREDICATE_TYPE, LFC.id("replaceable"), REPLACEABLE);
        Registry.register(BuiltInRegistries.BLOCK_PREDICATE_TYPE, LFC.id("dry_replaceable"), DRY);
        Registry.register(BuiltInRegistries.BLOCK_PREDICATE_TYPE, LFC.id("would_survive_with_fluid"), SURVIVE);
        Registry.register(BuiltInRegistries.BLOCK_STATE_PROVIDER_TYPE, LFC.id("random_property"), RandomProperty.CODEC);
    }

    private enum AirOrEmpty implements BlockPredicate
    {
        INSTANCE;
        static final MapCodec<AirOrEmpty> CODEC = MapCodec.unit(INSTANCE);
        public boolean test(LevelAccessor level, BlockPos pos) { return StoneFalling.isAirOrEmptyFluid(level.getBlockState(pos)); }
        public BlockPredicateType<?> type() { return AIR; }
    }

    private enum Replaceable implements BlockPredicate
    {
        INSTANCE;
        static final MapCodec<Replaceable> CODEC = MapCodec.unit(INSTANCE);
        public boolean test(LevelAccessor level, BlockPos pos) { return ForestTrees.worldgenReplaceable(level.getBlockState(pos)); }
        public BlockPredicateType<?> type() { return REPLACEABLE; }
    }

    private enum DryReplaceable implements BlockPredicate
    {
        INSTANCE;
        static final MapCodec<DryReplaceable> CODEC = MapCodec.unit(INSTANCE);
        public boolean test(LevelAccessor level, BlockPos pos) { return ForestTrees.worldgenReplaceable(level.getBlockState(pos)) && level.getFluidState(pos).isEmpty(); }
        public BlockPredicateType<?> type() { return DRY; }
    }

    private record WouldSurvive(Vec3i offset, BlockState state) implements BlockPredicate
    {
        static final MapCodec<WouldSurvive> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Vec3i.offsetCodec(16).optionalFieldOf("offset", Vec3i.ZERO).forGetter(WouldSurvive::offset),
            STATE.fieldOf("state").forGetter(WouldSurvive::state)
        ).apply(i, WouldSurvive::new));
        public boolean test(LevelAccessor level, BlockPos pos)
        {
            BlockState filled = fill(state, level.getFluidState(pos).getType());
            return filled != null && filled.canSurvive(level, pos.offset(offset));
        }
        public BlockPredicateType<?> type() { return SURVIVE; }
    }

    static BlockState fill(BlockState state, Fluid fluid)
    {
        if (state.getFluidState().getType() == fluid) return state;
        if (state.isAir()) return fluid.defaultFluidState().createLegacyBlock();
        // River currents are a distinct fluid. The source IFluidLoggable properties never accepted them.
        if (fluid == RiverWater.RIVER) return null;
        Property<?> property = state.getBlock().getStateDefinition().getProperty("fluid");
        if (property != null)
        {
            // Match the actual registered fluid exposed by each possible value of the block's fluid property.
            for (Comparable<?> value : property.getPossibleValues())
            {
                BlockState candidate = withValue(state, property, value);
                if (candidate.getFluidState().getType() == fluid) return candidate;
            }
            return null;
        }
        if (state.hasProperty(BlockStateProperties.WATERLOGGED))
        {
            if (fluid == Fluids.WATER) return state.setValue(BlockStateProperties.WATERLOGGED, true);
            if (fluid == Fluids.EMPTY) return state.setValue(BlockStateProperties.WATERLOGGED, false);
        }
        return null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState withValue(BlockState state, Property property, Comparable value) { return state.setValue(property, value); }

    record SpecialRoot(float skewChance)
    {
        static final Codec<SpecialRoot> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.FLOAT.fieldOf("skew_chance").forGetter(SpecialRoot::skewChance)
        ).apply(i, SpecialRoot::new));
    }

    private static final class RandomProperty implements BlockStateProvider
    {
        static final MapCodec<RandomProperty> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            STATE.fieldOf("state").forGetter(c -> c.state),
            Codec.STRING.fieldOf("property").forGetter(c -> c.propertyName)
        ).apply(i, RandomProperty::new));
        private final BlockState state;
        private final String propertyName;
        private final Function<RandomSource, BlockState> setter;

        RandomProperty(BlockState state, String propertyName)
        {
            this.state = state;
            this.propertyName = propertyName;
            Property<?> property = state.getBlock().getStateDefinition().getProperty(propertyName);
            this.setter = property == null ? random -> state : setter(property);
        }
        private <T extends Comparable<T>> Function<RandomSource, BlockState> setter(Property<T> property)
        {
            List<T> values = new ArrayList<>(property.getPossibleValues());
            return random -> state.setValue(property, values.get(random.nextInt(values.size())));
        }
        public MapCodec<? extends BlockStateProvider> codec() { return CODEC; }
        public BlockState getState(LevelAccessor level, RandomSource random, BlockPos pos) { return setter.apply(random); }
    }

    private WorldgenPredicates() {}
}

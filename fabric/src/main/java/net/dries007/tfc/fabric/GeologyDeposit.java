/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import com.mojang.datafixers.util.Either;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.dries007.tfc.fabric.world.noise.Metaballs2D;

/** The upstream SoilDiscFeature, with configuration decoded from the active data pack. */
record GeologyDeposit(GeologyDeposit.Config config) implements Feature
{
    record Replacement(Block replace, BlockState with)
    {
        private static final Codec<BlockState> STATE = Codec.either(
            BuiltInRegistries.BLOCK.byNameCodec().xmap(Block::defaultBlockState, BlockState::getBlock), Codec.PASSTHROUGH
        ).flatXmap(value -> value.map(DataResult::success, dynamic -> {
            try { return DataResult.success(GeologyVein.blockState(dynamic.convert(JsonOps.INSTANCE).getValue())); }
            catch (RuntimeException e) { return DataResult.error(() -> "Invalid soil disc state: " + e.getMessage()); }
        }), state -> state == state.getBlock().defaultBlockState()
            ? DataResult.success(Either.left(state))
            : BlockState.CODEC.encodeStart(JsonOps.INSTANCE, state).map(json -> Either.right(new Dynamic<>(JsonOps.INSTANCE, json))));
        static final Codec<Replacement> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BuiltInRegistries.BLOCK.byNameCodec().fieldOf("replace").forGetter(Replacement::replace),
            STATE.fieldOf("with").forGetter(Replacement::with)
        ).apply(instance, Replacement::new));
    }

    record Config(List<Replacement> states, int minRadius, int maxRadius, int height, float integrity)
    {
        static final Codec<Config> CODEC = RecordCodecBuilder.<Config>create(instance -> instance.group(
            Replacement.CODEC.listOf().fieldOf("states").forGetter(Config::states),
            Codec.intRange(1, 16).fieldOf("min_radius").forGetter(Config::minRadius),
            Codec.intRange(1, 16).fieldOf("max_radius").forGetter(Config::maxRadius),
            Codec.intRange(0, 64).fieldOf("height").forGetter(Config::height),
            Codec.floatRange(0f, 1f).optionalFieldOf("integrity", 1f).forGetter(Config::integrity)
        ).apply(instance, Config::new)).comapFlatMap(config -> {
            if (config.minRadius > config.maxRadius) return DataResult.error(() -> "min_radius exceeds max_radius");
            if (config.states.size() > 1024) return DataResult.error(() -> "too many soil disc states");
            return DataResult.success(config);
        }, config -> config);
    }

    static final MapCodec<GeologyDeposit> CODEC = Config.CODEC.fieldOf("config").xmap(GeologyDeposit::new, GeologyDeposit::config);

    static void register()
    {
        Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("geology_deposit"), CODEC);
    }

    @Override public MapCodec<GeologyDeposit> codec() { return CODEC; }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin)
    {
        if (!(generator instanceof TFCChunkGenerator)) return false;
        final Map<Block, BlockState> states = new IdentityHashMap<>();
        for (Replacement entry : config.states) states.put(entry.replace, entry.with);
        final int radius = config.maxRadius > config.minRadius
            ? config.minRadius + random.nextInt(config.maxRadius - config.minRadius) : config.minRadius;
        final Metaballs2D noise = Metaballs2D.simple(new XoroshiroRandomSource(random.nextLong(), random.nextLong()), radius * 2);
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        boolean placed = false;
        for (int x = origin.getX() - radius; x <= origin.getX() + radius; x++)
            for (int z = origin.getZ() - radius; z <= origin.getZ() + radius; z++)
                if (noise.inside(x - origin.getX(), z - origin.getZ()))
                    for (int y = origin.getY() - config.height; y <= origin.getY() + config.height; y++)
                        if (random.nextFloat() < config.integrity && level.isInsideBuildHeight(y))
                        {
                            cursor.set(x, y, z);
                            final BlockState replacement = states.get(level.getBlockState(cursor).getBlock());
                            if (replacement != null) { level.setBlock(cursor, replacement, 2); placed = true; }
                        }
        return placed;
    }
}

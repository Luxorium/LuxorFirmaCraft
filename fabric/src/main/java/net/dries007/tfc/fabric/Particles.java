/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.ParticleUtils;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;

/** The original particle types and the shared places that emit them. */
final class Particles
{
    enum Butterfly
    {
        GOLDEN_BIRDWING(23f, 30f, 300f, 500f), PAPILIO_RUMANZOVIA(20f, 30f, 400f, 500f), PAPILIO_PALINURUS(21f, 30f, 300f, 500f),
        PEACOCK(10f, 30f, 120f, 410f), SERICINUS(15f, 18f, 150f, 400f), PAPILIO_BLUMEI(18f, 24f, 300f, 500f),
        ADONIS_BLUE(10f, 20f, 150f, 400f), SILVERWASHED_FRITILLARY(9f, 15f, 150f, 250f);
        final float minTemp, maxTemp, minRain, maxRain;
        Butterfly(float minTemp, float maxTemp, float minRain, float maxRain) { this.minTemp = minTemp; this.maxTemp = maxTemp; this.minRain = minRain; this.maxRain = maxRain; }
    }
    enum Moth
    {
        MOTH_SATURNIA(4f, 16f, 150f, 400f), MOTH_ARGEMA(15f, 30f, 300f, 500f), MOTH_ATTACUS(14f, 30f, 330f, 500f),
        MOTH_LUNA(4f, 30f, 100f, 500f), MOTH_DIAPHORA(6f, 16f, 150f, 400f), MOTH_TROSIA(14f, 30f, 330f, 500f);
        final float minTemp, maxTemp, minRain, maxRain;
        Moth(float minTemp, float maxTemp, float minRain, float maxRain) { this.minTemp = minTemp; this.maxTemp = maxTemp; this.minRain = minRain; this.maxRain = maxRain; }
    }

    static final SimpleParticleType BUBBLE = simple("bubble"), BUBBLE_COLUMN_UP = simple("bubble_column_up"),
        BUBBLE_COLUMN_DOWN = simple("bubble_column_down"), WATER_FLOW = simple("water_flow"), STEAM = simple("steam"),
        NITROGEN = simple("nitrogen"), PHOSPHORUS = simple("phosphorus"), POTASSIUM = simple("potassium"),
        COMPOST_READY = simple("compost_ready"), COMPOST_ROTTEN = simple("compost_rotten"), SLEEP = simple("sleep"),
        LEAF = simple("leaf"), WIND = simple("wind"), SNOWFLAKE = simple("snowflake"), FLYING_SNOWFLAKE = simple("flying_snowflake"),
        FEATHER = simple("feather"), SPARK = simple("spark");
    static final ParticleType<BlockParticleOption> FALLING_LEAF = type("falling_leaf", BlockParticleOption::codec, BlockParticleOption::streamCodec);
    static final Map<Butterfly, SimpleParticleType> BUTTERFLIES = new EnumMap<>(Butterfly.class);
    static final Map<Moth, SimpleParticleType> MOTHS = new EnumMap<>(Moth.class);
    static final List<SimpleParticleType> SMOKES = List.of(simple("smoke_0"), simple("smoke_1"), simple("smoke_2"), simple("smoke_3"), simple("smoke_4"));
    static final ParticleType<FluidOption> FLUID_DRIP = fluid("fluid_drip"), FLUID_FALL = fluid("fluid_fall"), FLUID_LAND = fluid("fluid_land"),
        BARREL_DRIP = fluid("barrel_drip"), BARREL_SPILL = fluid("barrel_spill");
    static
    {
        for (Butterfly value : Butterfly.values()) BUTTERFLIES.put(value, simple(value.name().toLowerCase(Locale.ROOT)));
        for (Moth value : Moth.values()) MOTHS.put(value, simple(value.name().toLowerCase(Locale.ROOT)));
    }

    record FluidOption(ParticleType<FluidOption> type, Fluid fluid) implements ParticleOptions
    {
        @Override public ParticleType<?> getType() { return type; }
    }

    static void register() {}

    private static SimpleParticleType simple(String name)
    {
        return Registry.register(BuiltInRegistries.PARTICLE_TYPE, LFC.id(name), net.fabricmc.fabric.api.particle.v1.FabricParticleTypes.simple(false));
    }

    private static ParticleType<FluidOption> fluid(String name)
    {
        return type(name, type -> BuiltInRegistries.FLUID.byNameCodec().xmap(fluid -> new FluidOption(type, fluid), FluidOption::fluid).fieldOf("fluid"),
            type -> ByteBufCodecs.registry(Registries.FLUID).map(fluid -> new FluidOption(type, fluid), FluidOption::fluid));
    }

    private static <T extends ParticleOptions> ParticleType<T> type(String name, Function<ParticleType<T>, MapCodec<T>> codec,
        Function<ParticleType<T>, StreamCodec<? super RegistryFriendlyByteBuf, T>> stream)
    {
        return Registry.register(BuiltInRegistries.PARTICLE_TYPE, LFC.id(name), new ParticleType<T>(false)
        {
            @Override public MapCodec<T> codec() { return codec.apply(this); }
            @Override public StreamCodec<? super RegistryFriendlyByteBuf, T> streamCodec() { return stream.apply(this); }
        });
    }

    static float triangle(RandomSource random) { return random.nextFloat() - random.nextFloat() * 0.5f; }

    static SimpleParticleType butterfly(float temperature, float rain, RandomSource random)
    {
        final Butterfly fly = Butterfly.values()[random.nextInt(Butterfly.values().length)];
        return fly.minTemp < temperature && temperature < fly.maxTemp && fly.minRain < rain && rain < fly.maxRain ? BUTTERFLIES.get(fly) : null;
    }

    static SimpleParticleType moth(float temperature, float rain, RandomSource random)
    {
        final Moth moth = Moth.values()[random.nextInt(Moth.values().length)];
        return moth.minTemp < temperature && temperature < moth.maxTemp && moth.minRain < rain && rain < moth.maxRain ? MOTHS.get(moth) : null;
    }

    static void leaves(ServerLevel level, double x, double y, double z, int count) { level.sendParticles(LEAF, x, y, z, count, 0, 0, 0, 0.3f); }

    static void leaves(ServerLevel level, BlockPos pos, RandomSource random)
    { leaves(level, pos.getX() + random.nextFloat(), pos.getY() + random.nextFloat(), pos.getZ() + random.nextFloat(), 1); }

    /** A leaf, or snow resting on the leaves, falling into open air. */
    static void fallingLeaf(Level level, BlockPos pos, BlockState state, RandomSource random)
    {
        if (!level.getBlockState(pos.below()).isAir()) return;
        ParticleUtils.spawnParticleBelow(level, pos, random, level.getBlockState(pos.above()).is(BlockTags.SNOW) && random.nextBoolean()
            ? SNOWFLAKE : new BlockParticleOption(FALLING_LEAF, state));
    }

    static void dripRainwater(Level level, BlockPos pos, RandomSource random)
    {
        if (!level.isRainingAt(pos.above()) || random.nextInt(15) != 1) return;
        final BlockPos below = pos.below();
        final BlockState state = level.getBlockState(below);
        if (!state.canOcclude() || !state.isFaceSturdy(level, below, Direction.UP))
            ParticleUtils.spawnParticleBelow(level, pos, random, ParticleTypes.DRIPPING_WATER);
    }

    static void nutrients(ServerLevel level, BlockPos pos, float nitrogen, float phosphorus, float potassium)
    {
        nutrient(level, pos, NITROGEN, nitrogen);
        nutrient(level, pos, PHOSPHORUS, phosphorus);
        nutrient(level, pos, POTASSIUM, potassium);
    }

    private static void nutrient(ServerLevel level, BlockPos pos, SimpleParticleType particle, float amount)
    {
        final RandomSource random = level.getRandom();
        for (int i = 0; i < (int) (amount > 0 ? Math.clamp(amount * 10, 1f, 5f) : 0); i++)
            level.sendParticles(particle, pos.getX() + random.nextFloat(), pos.getY() + random.nextFloat() / 5D, pos.getZ() + random.nextFloat(), 0, 0, 0, 0, 1);
    }

    private Particles() {}
}

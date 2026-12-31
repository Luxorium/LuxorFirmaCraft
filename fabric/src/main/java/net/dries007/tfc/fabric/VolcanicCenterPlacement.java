/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.function.Consumer;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.InclusiveRange;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.dries007.tfc.fabric.world.Seed;
import net.dries007.tfc.fabric.world.biome.BiomeExtension;
import net.dries007.tfc.fabric.world.biome.TFCBiomes;
import net.dries007.tfc.fabric.world.volcano.CenteredFeatureNoise;
import net.dries007.tfc.fabric.world.volcano.CenteredFeatureNoiseSampler;

/** Selects the in-chunk center of a TFC cinder cone or tuya. */
final class VolcanicCenterPlacement implements PlacementModifier
{
    static final MapCodec<VolcanicCenterPlacement> CODEC = Codec.STRING.fieldOf("kind")
        .xmap(VolcanicCenterPlacement::new, VolcanicCenterPlacement::kind);
    private final String kind;
    private final ThreadLocal<Sampler> localSampler = new ThreadLocal<>();
    VolcanicCenterPlacement(String kind) { this.kind = kind; }
    String kind() { return kind; }
    private record Sampler(long seed, CenteredFeatureNoiseSampler value) {}

    static void register() { Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("volcanic_center"), CODEC); }
    @Override public MapCodec<VolcanicCenterPlacement> codec() { return CODEC; }
    @Override public InclusiveRange<Integer> modifyXzDomain(InclusiveRange<Integer> range)
    { return new InclusiveRange<>(range.minInclusive() - 15, range.maxInclusive() + 15); }

    @Override public void modify(PlacementContext context, RandomSource random, BlockPos pos, Consumer<BlockPos> output)
    {
        WorldGenLevel level = context.level();
        final long seed = level.getSeed();
        Sampler local = localSampler.get();
        if (local == null || local.seed() != seed)
        {
            CenteredFeatureNoiseSampler value = switch (kind) {
                case "volcano" -> CenteredFeatureNoise.cinder(Seed.unsafeOf(seed));
                case "tuya" -> CenteredFeatureNoise.tuya(Seed.unsafeOf(seed));
                default -> null;
            };
            local = new Sampler(seed, value);
            localSampler.set(local);
        }
        final CenteredFeatureNoiseSampler sampler = local.value();
        if (sampler == null) return;
        BiomeExtension biome = extension(level, pos);
        if (biome == null || !sampler.isValidBiome(biome)) return;
        BlockPos center = sampler.calculateCenter(pos, biome);
        if (center == null || SectionPos.blockToSectionCoord(center.getX()) != SectionPos.blockToSectionCoord(pos.getX())
            || SectionPos.blockToSectionCoord(center.getZ()) != SectionPos.blockToSectionCoord(pos.getZ())) return;
        BiomeExtension centerBiome = extension(level, center);
        if (centerBiome != null && sampler.isValidBiome(centerBiome)) output.accept(center);
    }
    static BiomeExtension extension(WorldGenLevel level, BlockPos pos)
    {
        return level.getBiome(pos).unwrapKey().map(key -> TFCBiomes.extensions().getValue(key.identifier())).orElse(null);
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.function.Consumer;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.InclusiveRange;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.dries007.tfc.fabric.util.Helpers;
import net.dries007.tfc.fabric.world.Seed;
import net.dries007.tfc.fabric.world.biome.BiomeExtension;
import net.dries007.tfc.fabric.world.noise.Cellular2D;
import net.dries007.tfc.fabric.world.volcano.CenteredFeatureNoise;
import net.dries007.tfc.fabric.world.volcano.CenteredFeatureNoiseSampler;

/** The original stratovolcano center and offset crater selectors used by lakes. */
final class StratovolcanoCenterPlacement implements PlacementModifier
{
    static final MapCodec<StratovolcanoCenterPlacement> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Codec.STRING.optionalFieldOf("variant", "all").forGetter(StratovolcanoCenterPlacement::variant),
        Codec.BOOL.optionalFieldOf("use_offset_center", false).forGetter(StratovolcanoCenterPlacement::offset),
        Codec.floatRange(0, 1).optionalFieldOf("hash_min", 0f).forGetter(StratovolcanoCenterPlacement::hashMin),
        Codec.floatRange(0, 1).optionalFieldOf("hash_max", 1f).forGetter(StratovolcanoCenterPlacement::hashMax)
    ).apply(i, StratovolcanoCenterPlacement::new));
    private final String variant;
    private final boolean offset;
    private final float hashMin, hashMax;
    private final ThreadLocal<Sampler> localSampler = new ThreadLocal<>();

    StratovolcanoCenterPlacement(String variant, boolean offset, float hashMin, float hashMax)
    { this.variant = variant; this.offset = offset; this.hashMin = hashMin; this.hashMax = hashMax; }
    String variant() { return variant; }
    boolean offset() { return offset; }
    float hashMin() { return hashMin; }
    float hashMax() { return hashMax; }
    private record Sampler(long seed, CenteredFeatureNoiseSampler value) {}

    static void register() { Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("stratovolcano_center"), CODEC); }
    @Override public MapCodec<StratovolcanoCenterPlacement> codec() { return CODEC; }
    @Override public InclusiveRange<Integer> modifyXzDomain(InclusiveRange<Integer> range)
    { return new InclusiveRange<>(range.minInclusive() - 15, range.maxInclusive() + 15); }

    @Override public void modify(PlacementContext context, RandomSource random, BlockPos pos, Consumer<BlockPos> output)
    {
        final WorldGenLevel level = context.level();
        final long seed = level.getSeed();
        Sampler local = localSampler.get();
        if (local == null || local.seed() != seed)
        {
            local = new Sampler(seed, CenteredFeatureNoise.stratovolcano(Seed.unsafeOf(seed)));
            localSampler.set(local);
        }
        final var sampler = local.value();
        final BiomeExtension biome = VolcanicCenterPlacement.extension(level, pos);
        if (biome == null || !sampler.isValidBiome(biome)) return;
        final Cellular2D.Cell cell = sampler.getCellularNoise().cell(pos.getX(), pos.getZ());
        final var at = sampler.getVolcanoVariant(cell);
        if (at == null || !(variant.equals("all") || variant.equals(at.name()))) return;
        final BlockPos center;
        final double hash;
        if (offset && at.name().equals("crater_lake"))
        {
            final Offset crater = craterLake(cell);
            center = new BlockPos((int) crater.x(), 0, (int) crater.z());
            hash = crater.hash();
        }
        else if (offset && at.name().equals("kelimutu"))
        {
            final Offset crater = kelimutu(pos, cell);
            center = new BlockPos((int) crater.x(), 0, (int) crater.z());
            hash = crater.hash();
        }
        else
        {
            center = sampler.calculateCenter(pos, biome);
            hash = Helpers.hashDouble(cell.noise(), 3199);
        }
        if (hash < hashMin || hash > hashMax || center == null
            || SectionPos.blockToSectionCoord(center.getX()) != SectionPos.blockToSectionCoord(pos.getX())
            || SectionPos.blockToSectionCoord(center.getZ()) != SectionPos.blockToSectionCoord(pos.getZ())) return;
        final BiomeExtension centerBiome = VolcanicCenterPlacement.extension(level, center);
        if (centerBiome != null && sampler.isValidBiome(centerBiome)) output.accept(center);
    }
    private static double distance(BlockPos pos, double x, double z)
    { return (pos.getX() - x) * (pos.getX() - x) + (pos.getZ() - z) * (pos.getZ() - z); }

    record Offset(double x, double z, double hash) {}
    static Offset craterLake(Cellular2D.Cell cell)
    {
        final double xOffset = -45 + 90 * Helpers.hashDouble(cell.noise(), 6);
        final double zOffset = -45 + 90 * Helpers.hashDouble(cell.noise(), 7);
        return new Offset(cell.x() + xOffset, cell.y() + zOffset, Helpers.hashDouble(cell.noise(), 3200));
    }
    static Offset kelimutu(BlockPos pos, Cellular2D.Cell cell)
    {
        final double noise = cell.noise(), x0 = cell.x(), z0 = cell.y();
        final double rx1 = 2 * (0.5 - Helpers.hashDouble(noise, 68));
        final double rz1 = 2 * (0.5 - Helpers.hashDouble(noise, 69));
        final double x1 = x0 + (rx1 > 0 ? 20 + rx1 * 70 : -20 + rx1 * 70);
        final double z1 = z0 + (rz1 > 0 ? 20 + rz1 * 70 : -20 + rz1 * 70);
        double x = x0, z = z0, distance = distance(pos, x0, z0);
        double hash = Helpers.hashDouble(noise, 3199);
        final double d1 = distance(pos, x1, z1);
        if (!(distance < d1)) { x = x1; z = z1; distance = d1; hash = Helpers.hashDouble(noise, 3201); }
        if (Helpers.hashDouble(noise, 1066) > 0.3)
        {
            final double rx2 = 2 * (0.5 - Helpers.hashDouble(noise, 71));
            final double rz2 = 2 * (0.5 - Helpers.hashDouble(noise, 72));
            final double x2 = x0 + (rx2 > 0 ? 20 + rx2 * 70 : -20 + rx2 * 73);
            final double z2 = z0 + (rz2 > 0 ? 20 + rz2 * 70 : -20 + rz2 * 74);
            if (distance(pos, x2, z2) < distance) { x = x2; z = z2; hash = Helpers.hashDouble(noise, 3202); }
        }
        return new Offset(x, z, hash);
    }
}

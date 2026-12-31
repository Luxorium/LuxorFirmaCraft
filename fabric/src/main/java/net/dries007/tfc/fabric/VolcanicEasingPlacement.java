/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.function.Consumer;
import net.dries007.tfc.fabric.util.Helpers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.InclusiveRange;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.dries007.tfc.fabric.world.Seed;
import net.dries007.tfc.fabric.world.volcano.CenteredFeatureNoise;
import net.dries007.tfc.fabric.world.volcano.CenteredFeatureNoiseSampler;

/** Source volcanic placement filter for features inside a centered volcano. */
final class VolcanicEasingPlacement implements PlacementModifier
{
    static final MapCodec<VolcanicEasingPlacement> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Codec.STRING.fieldOf("kind").forGetter(p -> p.kind),
        Codec.floatRange(0, 1).optionalFieldOf("min_easing", 0f).forGetter(p -> p.min),
        Codec.floatRange(0, 1).optionalFieldOf("max_easing", 1f).forGetter(p -> p.max),
        Codec.STRING.optionalFieldOf("variant", "all").forGetter(p -> p.variant),
        Codec.floatRange(0, 1).optionalFieldOf("hash_min", 0f).forGetter(p -> p.hashMin),
        Codec.floatRange(0, 1).optionalFieldOf("hash_max", 1f).forGetter(p -> p.hashMax)
    ).apply(i, VolcanicEasingPlacement::new));
    private record Sampler(long seed, CenteredFeatureNoiseSampler value) {}
    private final String kind;
    private final float min, max, hashMin, hashMax;
    private final String variant;
    private final ThreadLocal<Sampler> local = new ThreadLocal<>();
    VolcanicEasingPlacement(String kind, float min, float max, String variant, float hashMin, float hashMax)
    { this.kind = kind; this.min = min; this.max = max; this.variant = variant; this.hashMin = hashMin; this.hashMax = hashMax; }
    static void register() { Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("volcanic_easing"), CODEC); }
    @Override public MapCodec<VolcanicEasingPlacement> codec() { return CODEC; }
    @Override public InclusiveRange<Integer> modifyXzDomain(InclusiveRange<Integer> range) { return range; }

    @Override public void modify(PlacementContext context, RandomSource random, BlockPos pos, Consumer<BlockPos> output)
    {
        final long seed = context.level().getSeed();
        Sampler cached = local.get();
        if (cached == null || cached.seed() != seed)
        {
            final var sampler = switch (kind) {
                case "volcano" -> CenteredFeatureNoise.cinder(Seed.unsafeOf(seed));
                case "tuya" -> CenteredFeatureNoise.tuya(Seed.unsafeOf(seed));
                case "stratovolcano" -> CenteredFeatureNoise.stratovolcano(Seed.unsafeOf(seed));
                default -> null;
            };
            cached = new Sampler(seed, sampler);
            local.set(cached);
        }
        final var sampler = cached.value();
        if (sampler == null) return;
        final var biome = VolcanicCenterPlacement.extension(context.level(), pos);
        if (biome == null || !sampler.isValidBiome(biome)) return;
        if (kind.equals("stratovolcano"))
        {
            final var cell = sampler.getCellularNoise().cell(pos.getX(), pos.getZ());
            final var at = sampler.getVolcanoVariant(cell);
            if (at == null || !(variant.equals("all") || variant.equals(at.name()))) return;
            final double hash = Helpers.hashDouble(cell.noise(), 3199);
            if (hash < hashMin || hash > hashMax) return;
        }
        final float easing = sampler.calculateEasing(pos, biome);
        if (easing > min && easing < max) output.accept(pos);
    }
}

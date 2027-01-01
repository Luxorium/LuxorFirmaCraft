/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;

import net.dries007.tfc.fabric.world.placement.ClimatePlacement;

/** TFC's climate-filtered random-spread placement, including vanilla locate support. */
public final class ClimateStructurePlacement extends RandomSpreadStructurePlacement
{
    private static final MapCodec<ClimateSettings> SETTINGS = RecordCodecBuilder.mapCodec(instance -> instance.group(
        Codec.intRange(0, 4096).fieldOf("spacing").forGetter(ClimateSettings::spacing),
        Codec.intRange(0, 4096).fieldOf("separation").forGetter(ClimateSettings::separation),
        RandomSpreadType.CODEC.optionalFieldOf("spread_type", RandomSpreadType.LINEAR).forGetter(ClimateSettings::spread),
        ClimatePlacement.CODEC.codec().fieldOf("climate").forGetter(ClimateSettings::climate)
    ).apply(instance, ClimateSettings::new));

    static final MapCodec<ClimateStructurePlacement> CODEC = RecordCodecBuilder.<ClimateStructurePlacement>mapCodec(instance ->
        placementCodec(instance).and(SETTINGS.forGetter(placement -> placement.settings)).apply(instance, ClimateStructurePlacement::new)
    ).validate(placement -> placement.spacing() <= placement.separation()
        ? DataResult.error(() -> "Spacing has to be larger than separation") : DataResult.success(placement));

    // A structure state is per generator and dimension. Weak keys do not keep unloaded worlds alive.
    private static final Map<ChunkGeneratorStructureState, TFCChunkGenerator> GENERATORS = Collections.synchronizedMap(new WeakHashMap<>());

    static void register()
    {
        Registry.register(BuiltInRegistries.STRUCTURE_PLACEMENT, LFC.id("climate"), CODEC);
    }

    static void bind(ChunkGeneratorStructureState state, TFCChunkGenerator generator)
    {
        GENERATORS.put(state, generator);
    }

    public boolean canLocate(net.minecraft.world.level.chunk.ChunkGenerator generator,
        net.minecraft.world.level.levelgen.RandomState random, int x, int z)
    {
        ChunkGeneratorStructureState selected = null;
        synchronized (GENERATORS)
        {
            for (var entry : GENERATORS.entrySet())
            {
                final ChunkGeneratorStructureState state = entry.getKey();
                if (entry.getValue() == generator && state.randomState() == random)
                {
                    selected = state;
                    break;
                }
            }
        }
        return selected != null && isStructureChunk(selected, x, z);
    }

    private final ClimateSettings settings;

    ClimateStructurePlacement(Vec3i locateOffset, FrequencyReductionMethod reduction, float frequency, int salt,
        Optional<ExclusionZone> exclusion, ClimateSettings settings)
    {
        super(locateOffset, reduction, frequency, salt, exclusion, settings.spacing(), settings.separation(), settings.spread());
        this.settings = settings;
    }

    @Override
    protected boolean isPlacementChunk(ChunkGeneratorStructureState state, int x, int z)
    {
        if (!super.isPlacementChunk(state, x, z)) return false;
        final TFCChunkGenerator generator = GENERATORS.get(state);
        if (generator == null) return false;
        final var environment = generator.region(state.getLevelSeed()).environment(x << 4, z << 4);
        final float rain = environment.rainfall().value00();
        final var climate = new Vegetation.Climate(environment.temperature().value00(),
            Math.min(500f, rain + environment.baseGroundwater().value00()), rain,
            environment.rainfallVariance().value00(), 0, environment.forestType());
        final WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        random.setLargeFeatureWithSalt(state.getLevelSeed(), x, z, salt());
        return climate.allows(settings.climate(), settings.climate().isFuzzy(), random);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Override
    public MapCodec<RandomSpreadStructurePlacement> codec()
    {
        // The vanilla parent narrows its return type; dispatch must return the registered codec itself.
        return (MapCodec) CODEC;
    }

    record ClimateSettings(int spacing, int separation, RandomSpreadType spread, ClimatePlacement climate) {}
}

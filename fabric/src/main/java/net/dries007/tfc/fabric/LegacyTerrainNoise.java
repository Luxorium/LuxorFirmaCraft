/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.Arrays;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderGetter;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Interval;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.synth.GradientNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;

import net.dries007.tfc.fabric.world.noise.Noise3D;

/** Double-precision Perlin sampling for the legacy-parity noise parameter format. */
public final class LegacyTerrainNoise implements Noise3D
{
    public static Noise3D create(RandomSource random, int firstOctave, double... amplitudes)
    {
        if (Arrays.stream(amplitudes).allMatch(amplitude -> amplitude == 0)) return (x, y, z) -> 0;
        return new LegacyTerrainNoise(random, firstOctave, amplitudes.clone());
    }

    public static Noise3D create(HolderGetter<NormalNoise> parameters, PositionalRandomFactory factory, ResourceKey<NormalNoise> key)
    {
        final NormalNoise configuration = parameters.getOrThrow(key).value();
        final JsonObject json = NormalNoise.DIRECT_CODEC.encodeStart(JsonOps.INSTANCE, configuration).result()
            .filter(element -> element.isJsonObject()).map(element -> element.getAsJsonObject()).orElse(null);
        if (json != null && json.has("base_octave"))
        {
            final int first = json.get("base_octave").getAsInt();
            final int count = json.has("octave_count") ? json.get("octave_count").getAsInt() : 1;
            final double[] amplitudes = new double[count];
            Arrays.fill(amplitudes, 1);
            if (json.has("amplitude_modifiers"))
            {
                final JsonArray modifiers = json.getAsJsonArray("amplitude_modifiers");
                for (int i = 0; i < Math.min(count, modifiers.size()); i++) amplitudes[i] = modifiers.get(i).getAsDouble();
            }
            if (configuration.equals(NormalNoise.createParity(first, amplitudes)))
            {
                if (Arrays.stream(amplitudes).allMatch(amplitude -> amplitude == 0)) return (x, y, z) -> 0;
                return new LegacyTerrainNoise(factory.fromHashOf(key.identifier()), first, amplitudes);
            }
        }
        final var noise = Noises.instantiate(parameters, factory, key);
        return (x, y, z) -> noise.get(x, y, z);
    }

    private final Octave[][] octaves;
    private final double[] amplitudes;
    private final double firstFrequency, firstWeight, normalization;

    private LegacyTerrainNoise(RandomSource random, int first, double[] amplitudes)
    {
        this.amplitudes = amplitudes;
        octaves = new Octave[2][amplitudes.length];
        for (int bank = 0; bank < 2; bank++)
        {
            final PositionalRandomFactory fork = random.forkPositional();
            for (int i = 0; i < amplitudes.length; i++)
                if (amplitudes[i] != 0) octaves[bank][i] = new Octave(fork.fromHashOf("octave_" + (first + i)));
        }
        firstFrequency = Math.pow(2, first);
        firstWeight = Math.pow(2, amplitudes.length - 1) / (Math.pow(2, amplitudes.length) - 1);
        int min = 0, max = amplitudes.length - 1;
        while (min < amplitudes.length && amplitudes[min] == 0) min++;
        while (max >= 0 && amplitudes[max] == 0) max--;
        normalization = (1.0 / 6.0) / (0.1 * (1 + 1.0 / (max - min + 1)));
    }

    @Override
    public double noise(double x, double y, double z)
    {
        final double spacing = 1.0181268882175227;
        return (sample(0, x, y, z) + sample(1, x * spacing, y * spacing, z * spacing)) * normalization;
    }

    private double sample(int bank, double x, double y, double z)
    {
        double value = 0, frequency = firstFrequency, weight = firstWeight;
        for (int i = 0; i < amplitudes.length; i++)
        {
            final Octave octave = octaves[bank][i];
            if (octave != null)
                value += amplitudes[i] * octave.sample(wrap(x * frequency), wrap(y * frequency), wrap(z * frequency)) * weight;
            frequency *= 2;
            weight /= 2;
        }
        return value;
    }

    private static double wrap(double value)
    {
        return value - Math.floor(value / 33554432.0 + 0.5) * 33554432.0;
    }

    private static final class Octave extends GradientNoise
    {
        Octave(RandomSource random) { super(random); }

        double sample(double x, double y, double z)
        {
            x += offsetX;
            y += offsetY;
            z += offsetZ;
            final int ix = Mth.floor(x), iy = Mth.floor(y), iz = Mth.floor(z);
            final double dx = x - ix, dy = y - iy, dz = z - iz;
            return Mth.lerp3(fade(dx), fade(dy), fade(dz),
                dot(ix, iy, iz, dx, dy, dz), dot(ix + 1, iy, iz, dx - 1, dy, dz),
                dot(ix, iy + 1, iz, dx, dy - 1, dz), dot(ix + 1, iy + 1, iz, dx - 1, dy - 1, dz),
                dot(ix, iy, iz + 1, dx, dy, dz - 1), dot(ix + 1, iy, iz + 1, dx - 1, dy, dz - 1),
                dot(ix, iy + 1, iz + 1, dx, dy - 1, dz - 1), dot(ix + 1, iy + 1, iz + 1, dx - 1, dy - 1, dz - 1));
        }

        private double dot(int x, int y, int z, double dx, double dy, double dz)
        {
            return permuteToGrad(permute(permute(x) + y) + z).dot(dx, dy, dz);
        }

        private static double fade(double value)
        {
            return value * value * value * (value * (value * 6 - 15) + 10);
        }

        @Override public Interval range() { return PerlinNoise.RANGE; }
        @Override public float get(double x, double z) { return (float) sample(x, 0, z); }
        @Override public float get(double x, double y, double z) { return (float) sample(x, y, z); }
    }
}

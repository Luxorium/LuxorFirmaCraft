/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import net.dries007.tfc.fabric.world.noise.Noise2D;
import net.dries007.tfc.fabric.world.noise.OpenSimplex2D;
import net.dries007.tfc.fabric.world.surface.SurfaceBuilderContext.SurfaceState;

/** The upstream normal surface's climate-dependent soil selection. */
final class TerrainSurfaceSoil
{
    private static final Noise2D PATCH = new OpenSimplex2D(18273952837592L).octaves(2).spread(0.04f);
    private static final Noise2D SHORE_VARIANT = new OpenSimplex2D(36263276L).octaves(5).spread(0.0003f).abs();
    private static final Noise2D SHORE_GRAVEL = new OpenSimplex2D(124154L).octaves(3).spread(0.00002f);

    static BlockState select(SurfaceState layer, int x, int y, int z, int seaLevel, float temperature,
        float rainfall, float baseGroundwater, float rainVariance, BlockState raw, BlockState gravel,
        BlockState sand, BlockState seaLevelSand, BlockState cobble, boolean mafic)
    {
        if (layer == SurfaceState.RAW) return raw;
        if (layer == SurfaceState.GRAVEL) return gravel;
        if (layer == SurfaceState.COBBLE) return cobble;
        if (layer == SurfaceState.SAND) return sand;
        if (layer == SurfaceState.SNOW) return Blocks.SNOW_BLOCK.defaultBlockState();
        if (layer == SurfaceState.PACKED_ICE) return Blocks.PACKED_ICE.defaultBlockState();
        if (layer == SurfaceState.BLUE_ICE) return Blocks.BLUE_ICE.defaultBlockState();
        if (layer == SurfaceState.BASALT) return LFC.block("rock/raw/basalt").defaultBlockState();
        if (layer == SurfaceState.BASALT_GRAVEL) return LFC.block("rock/gravel/basalt").defaultBlockState();
        if (layer == SurfaceState.BASALT_COBBLE) return LFC.block("rock/cobble/basalt").defaultBlockState();
        if (layer == SurfaceState.TUFF) return LFC.block("rock/raw/tuff").defaultBlockState();
        if (layer == SurfaceState.TUFF_GRAVEL) return LFC.block("rock/gravel/tuff").defaultBlockState();
        if (layer == SurfaceState.GRANITE || layer == SurfaceState.DIORITE)
            return LFC.block("rock/raw/" + (layer == SurfaceState.GRANITE ? "granite" : "diorite")).defaultBlockState();
        if (layer == SurfaceState.GRANITE_GRAVEL || layer == SurfaceState.DIORITE_GRAVEL)
            return LFC.block("rock/gravel/" + (layer == SurfaceState.GRANITE_GRAVEL ? "granite" : "diorite")).defaultBlockState();
        if (layer == SurfaceState.LIMESTONE) return LFC.block("rock/raw/limestone").defaultBlockState();
        if (layer == SurfaceState.DOLOMITE) return LFC.block("rock/raw/dolomite").defaultBlockState();
        if (layer == SurfaceState.WHITE_SAND || layer == SurfaceState.YELLOW_SAND || layer == SurfaceState.PINK_SAND)
            return LFC.block("sand/" + (layer == SurfaceState.WHITE_SAND ? "white" : layer == SurfaceState.YELLOW_SAND ? "yellow" : "pink")).defaultBlockState();
        if (layer == SurfaceState.VOLCANIC_SHORE_SAND || layer == SurfaceState.VOLCANIC_SHORE_SANDSTONE)
        {
            final String color = baseGroundwater + rainfall > 420 ? "green" : "black";
            return LFC.block((layer == SurfaceState.VOLCANIC_SHORE_SAND ? "sand/" : "raw_sandstone/") + color).defaultBlockState();
        }
        if (layer == SurfaceState.DRY_MUD)
            return BuiltInRegistries.BLOCK.getOptional(LFC.id("hardened_clay")).orElse(Blocks.TERRACOTTA).defaultBlockState();
        if (layer == SurfaceState.SALTED_EARTH)
            return BuiltInRegistries.BLOCK.getOptional(LFC.id("halite")).orElse(Blocks.TERRACOTTA).defaultBlockState();
        if (layer == SurfaceState.RIVER_SAND) return seaLevelSand;
        if (layer == SurfaceState.OCEAN_MUD)
            return BuiltInRegistries.BLOCK.getOptional(LFC.id("mud/fluvisol")).orElse(Blocks.MUD).defaultBlockState();
        if (layer == SurfaceState.SHORE_SURFACE || layer == SurfaceState.SHORE_UNDERLAYER)
        {
            final float value = (float) SHORE_GRAVEL.noise(x, z);
            final double cutoff = Mth.clampedMap(temperature, -15, 25, -0.7, 0.7);
            if (value > cutoff) return layer == SurfaceState.SHORE_SURFACE ? gravel : raw;
            layer = layer == SurfaceState.SHORE_SURFACE ? SurfaceState.SHORE_SAND : SurfaceState.SHORE_SANDSTONE;
        }
        if (layer == SurfaceState.SHORE_SAND || layer == SurfaceState.SHORE_SANDSTONE
            || layer == SurfaceState.RARE_SHORE_SAND || layer == SurfaceState.RARE_SHORE_SANDSTONE)
        {
            final boolean sandstone = layer == SurfaceState.SHORE_SANDSTONE || layer == SurfaceState.RARE_SHORE_SANDSTONE;
            final boolean rare = layer == SurfaceState.RARE_SHORE_SAND || layer == SurfaceState.RARE_SHORE_SANDSTONE;
            final float value = (float) SHORE_VARIANT.noise(x, z);
            final String color;
            if (rare || value > (sandstone ? 0.8 : 0.55))
                color = baseGroundwater + rainfall > 300 && temperature > 15 ? "pink"
                    : mafic ? (baseGroundwater + rainfall > 300 ? "green" : "black") : "white";
            else if (value > (sandstone ? 0.4 : 0.2)) color = "yellow";
            else if (value > (sandstone ? 0.2 : 0.1)) color = sandstone ? "red" : "brown";
            else color = sandstone ? "brown" : "red";
            return LFC.block((sandstone ? "raw_sandstone/" : "sand/") + color).defaultBlockState();
        }
        final float noise = (float) PATCH.noise(x, z);
        long hash = 729375982L ^ ((long) x * 501125321) ^ ((long) y * 1136930381) ^ z;
        hash *= 0x27d4eb2d;
        final int bits = (int) hash & 127;
        final long sandHash = (728275914L ^ ((long) x * 501125321) ^ ((long) y * 1136930381) ^ z) * 0x27d4eb2d;
        final BlockState sandAndGravel = ((int) sandHash & 127) > 48 ? sand : gravel;
        if (layer == SurfaceState.SAND_AND_GRAVEL) return sandAndGravel;
        final BlockState moraine = bits > 96 ? cobble : gravel;
        if (layer == SurfaceState.MORAINE) return moraine;
        if (layer == SurfaceState.BASALT_MORAINE)
            return LFC.block(bits > 96 ? "rock/cobble/basalt" : "rock/gravel/basalt").defaultBlockState();
        final float dither = bits * (1f / 64) - 1;
        final float adjusted = y > 0 ? temperature - Math.clamp((y - seaLevel) * 0.16225f, 0f, 17.822f)
            : Mth.lerp((y + 64f) / 64f, 15f, temperature);
        final int rainIndex = (int) Mth.clampedMap(rainfall + baseGroundwater + 15 * noise + 10 * dither, 35, 450, 3, 17.99f);
        final int tempIndex = (int) Mth.clampedMap(adjusted, -19 + 0.5 * noise + 0.5 * dither, -4, 0, 17.99f);
        final int index = Math.min(rainIndex, tempIndex);
        if (layer == SurfaceState.SNOWY_SAND || layer == SurfaceState.SNOWY_RAW || layer == SurfaceState.SNOWY_MORAINE)
            return index < 2 || (index == 2 && bits > 63) ? Blocks.SNOW_BLOCK.defaultBlockState()
                : layer == SurfaceState.SNOWY_SAND ? sand : layer == SurfaceState.SNOWY_MORAINE ? moraine : raw;
        if (layer == SurfaceState.SNOWY_GRAVEL || layer == SurfaceState.SNOWY_COBBLE || layer == SurfaceState.SNOWY_SAND_AND_GRAVEL)
            return index < 2 || (index == 2 && bits > 63) ? Blocks.SNOW_BLOCK.defaultBlockState()
                : layer == SurfaceState.SNOWY_GRAVEL ? gravel : layer == SurfaceState.SNOWY_COBBLE ? cobble : sandAndGravel;
        if (layer == SurfaceState.SNOWY_BASALT || layer == SurfaceState.SNOWY_BASALT_GRAVEL
            || layer == SurfaceState.SNOWY_BASALT_COBBLE || layer == SurfaceState.SNOWY_BASALT_MORAINE)
        {
            if (index < 2 || (index == 2 && bits > 63)) return Blocks.SNOW_BLOCK.defaultBlockState();
            final String type = layer == SurfaceState.SNOWY_BASALT ? "raw"
                : layer == SurfaceState.SNOWY_BASALT_COBBLE || (layer == SurfaceState.SNOWY_BASALT_MORAINE && bits > 96) ? "cobble" : "gravel";
            return LFC.block("rock/" + type + "/basalt").defaultBlockState();
        }
        if (layer == SurfaceState.UNDER_GRAVEL)
            return index < 2 || (index == 2 && noise > 0) ? raw : gravel;
        final boolean silty = layer == SurfaceState.ATOLL_GRASS_TO_WHITE_SAND || layer == SurfaceState.ATOLL_GRASS_TO_YELLOW_SAND || layer == SurfaceState.ATOLL_GRASS_TO_PINK_SAND;
        final boolean top = silty || layer == SurfaceState.MUD || layer == SurfaceState.TOP_GRASS_TO_GRAVEL || layer == SurfaceState.TOP_GRASS_TO_SAND
            || layer == SurfaceState.VOLCANIC_TOP_GRASS_TO_GRAVEL || layer == SurfaceState.VOLCANIC_TOP_GRASS_TO_LOCAL_GRAVEL
            || layer == SurfaceState.VOLCANIC_TOP_GRASS_TO_TUFF_GRAVEL || layer == SurfaceState.VOLCANIC_TOP_GRASS_TO_GRANITE_GRAVEL
            || layer == SurfaceState.VOLCANIC_TOP_GRASS_TO_DIORITE_GRAVEL;
        final boolean volcanic = layer == SurfaceState.VOLCANIC_TOP_GRASS_TO_GRAVEL || layer == SurfaceState.VOLCANIC_MID_DIRT_TO_GRAVEL
            || layer == SurfaceState.VOLCANIC_TOP_GRASS_TO_LOCAL_GRAVEL || layer == SurfaceState.VOLCANIC_MID_DIRT_TO_LOCAL_GRAVEL
            || layer == SurfaceState.VOLCANIC_TOP_GRASS_TO_TUFF_GRAVEL || layer == SurfaceState.VOLCANIC_MID_DIRT_TO_TUFF_GRAVEL
            || layer == SurfaceState.VOLCANIC_TOP_GRASS_TO_GRANITE_GRAVEL || layer == SurfaceState.VOLCANIC_MID_DIRT_TO_GRANITE_GRAVEL
            || layer == SurfaceState.VOLCANIC_TOP_GRASS_TO_DIORITE_GRAVEL || layer == SurfaceState.VOLCANIC_MID_DIRT_TO_DIORITE_GRAVEL;
        final BlockState dry = silty ? LFC.block("sand/" + (layer == SurfaceState.ATOLL_GRASS_TO_WHITE_SAND ? "white" : layer == SurfaceState.ATOLL_GRASS_TO_YELLOW_SAND ? "yellow" : "pink")).defaultBlockState()
            : layer == SurfaceState.TOP_GRASS_TO_SAND || layer == SurfaceState.MID_DIRT_TO_SAND ? sand
            : layer == SurfaceState.VOLCANIC_TOP_GRASS_TO_GRAVEL || layer == SurfaceState.VOLCANIC_MID_DIRT_TO_GRAVEL
                ? LFC.block("rock/gravel/basalt").defaultBlockState()
            : layer == SurfaceState.VOLCANIC_TOP_GRASS_TO_TUFF_GRAVEL || layer == SurfaceState.VOLCANIC_MID_DIRT_TO_TUFF_GRAVEL
                ? LFC.block("rock/gravel/tuff").defaultBlockState()
            : layer == SurfaceState.VOLCANIC_TOP_GRASS_TO_GRANITE_GRAVEL || layer == SurfaceState.VOLCANIC_MID_DIRT_TO_GRANITE_GRAVEL
                ? LFC.block("rock/gravel/granite").defaultBlockState()
            : layer == SurfaceState.VOLCANIC_TOP_GRASS_TO_DIORITE_GRAVEL || layer == SurfaceState.VOLCANIC_MID_DIRT_TO_DIORITE_GRAVEL
                ? LFC.block("rock/gravel/diorite").defaultBlockState() : gravel;
        if (index == 0 || (top && index == 1)) return (top ? Blocks.SNOW_BLOCK : Blocks.PACKED_ICE).defaultBlockState();
        if (!top && index == 1) return noise > 0 ? Blocks.PACKED_ICE.defaultBlockState() : dry;
        if (top && index == 2) return bits > 63 ? Blocks.SNOW_BLOCK.defaultBlockState() : dry;
        if (index <= 3) return dry;
        final String drySoil = volcanic ? "andisol" : silty ? "fluvisol" : "aridisol";
        final BlockState coarse = BuiltInRegistries.BLOCK.getOptional(LFC.id("coarse_dirt/" + drySoil))
            .orElse(Blocks.COARSE_DIRT).defaultBlockState();
        if (index == 4) return bits > 63 ? dry : coarse;
        if (index == 5) return coarse;
        final String type = layer == SurfaceState.MUD ? "mud/" : top ? "grass/" : "dirt/";
        final BlockState arid = LFC.block(type + drySoil).defaultBlockState();
        if (index == 6) return bits > 63 ? coarse : arid;
        if (index == 7 || volcanic || silty || (index == 8 && noise > 0)) return arid;
        final String variant;
        if (baseGroundwater > 25 && Math.abs(rainVariance) > 0.5) variant = "fluvisol";
        else if (temperature < 16f) variant = "entisol";
        else if (temperature > 16.7f) variant = "oxisol";
        else variant = noise > 0 ? "oxisol" : "entisol";
        return LFC.block(type + variant).defaultBlockState();
    }

    private TerrainSurfaceSoil() {}
}

/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.world.Seed;
import net.dries007.tfc.fabric.world.biome.BiomeExtension;
import net.dries007.tfc.fabric.world.biome.BiomeNoise;
import net.dries007.tfc.fabric.world.biome.TFCBiomes;
import net.dries007.tfc.fabric.world.biome.BiomeSourceExtension;
import net.dries007.tfc.fabric.world.noise.Noise2D;
import net.dries007.tfc.fabric.world.noise.OpenSimplex2D;
import net.dries007.tfc.fabric.world.surface.SurfaceBuilderContext;
import net.dries007.tfc.fabric.world.surface.SurfaceBuilderContext.SurfaceState;
import net.dries007.tfc.fabric.world.surface.SurfaceTypes;
import net.dries007.tfc.fabric.world.surface.builder.IceSheetSurfaceBuilder;
import net.dries007.tfc.fabric.world.surface.builder.IceSheetShieldVolcanoSurfaceBuilder;
import net.dries007.tfc.fabric.world.surface.builder.ShieldVolcanoSurfaceBuilder;
import net.dries007.tfc.fabric.world.surface.builder.TuffRingsSurfaceBuilder;
import net.dries007.tfc.fabric.world.surface.builder.AtollSurfaceBuilder;
import net.dries007.tfc.fabric.world.surface.builder.BadlandsSurfaceBuilder;
import net.dries007.tfc.fabric.world.surface.builder.NormalSurfaceBuilder;
import net.dries007.tfc.fabric.world.volcano.CenteredFeatureNoise;
import net.dries007.tfc.fabric.world.volcano.CenteredFeatureNoiseSampler;

/** Dispatches the supported upstream biome surface builders. */
final class TerrainSurfaceRules
{
    private final Noise2D tide;
    private final Noise2D pattern, burren, plateau;
    private final Noise2D shilin, circles;
    private final Seed seed;
    private final java.util.Map<String, IceSheetSurfaceBuilder> iceBuilders = new java.util.HashMap<>();
    private final java.util.Map<String, IceSheetShieldVolcanoSurfaceBuilder> iceVolcanoBuilders = new java.util.HashMap<>();
    private final java.util.Map<String, ShieldVolcanoSurfaceBuilder> shieldBuilders = new java.util.HashMap<>();
    private final java.util.Map<String, AtollSurfaceBuilder> atollBuilders = new java.util.HashMap<>();
    private final java.util.Map<String, BadlandsSurfaceBuilder> badlandsBuilders = new java.util.HashMap<>();
    private final java.util.Map<String, Long> noiseSeeds;
    private final java.util.Map<String, Noise2D> surfaceNoises = new java.util.HashMap<>();
    private final CenteredFeatureNoiseSampler cinder, tuya, stratovolcano;
    private final BiomeExtension cinderBiome, tuyaBiome, tuffBiome, atollBiome, stratovolcanoBiome;
    private final TuffRingsSurfaceBuilder tuffSurface;
    private final TerrainFrozenOcean frozenOcean;

    TerrainSurfaceRules(long seed, BiomeSourceExtension source, int centerX, int centerZ, TerrainFrozenOcean frozenOcean)
    {
        this.frozenOcean = frozenOcean;
        this.seed = Seed.of(seed);
        noiseSeeds = SurfaceTypes.noiseSeeds(seed);
        tide = BiomeNoise.shoreTideLevelNoise(this.seed);
        pattern = BiomeNoise.patternedGround(seed);
        burren = BiomeNoise.burrenCrevices(seed);
        plateau = BiomeNoise.hills(seed, 22, 32);
        shilin = BiomeNoise.shilinRidges(seed);
        circles = BiomeNoise.stoneCircles(seed);
        cinder = CenteredFeatureNoise.cinder(this.seed);
        tuya = CenteredFeatureNoise.tuya(this.seed);
        cinderBiome = cinder.getCenterBiome(centerX, centerZ, source);
        tuyaBiome = tuya.getCenterBiome(centerX, centerZ, source);
        tuffBiome = CenteredFeatureNoise.tuffRing(this.seed).getCenterBiome(centerX, centerZ, source);
        atollBiome = CenteredFeatureNoise.atolls(this.seed).getCenterBiome(centerX, centerZ, source);
        stratovolcano = CenteredFeatureNoise.stratovolcano(this.seed);
        stratovolcanoBiome = stratovolcano.getCenterBiome(centerX, centerZ, source);
        tuffSurface = new TuffRingsSurfaceBuilder(this.seed);
    }

    void build(SurfaceBuilderContext context, BiomeExtension biome, BiomeExtension original, double weight,
        double slope, float groundwater, float rainfall, float temperature, net.minecraft.util.RandomSource random,
        int x, int z, int top, int floor, int minY, int preVolcanicHeight)
    {
        final int end = Math.max(minY, floor - 20);
        if (cinderBiome.hasCinderCones())
        {
            final float easing = cinder.calculateEasing(x, z, cinderBiome.getCenteredFeatureFrequency());
            if (easing > 0.6f && top > preVolcanicHeight)
            {
                cinderSurface(context, top, Math.max(minY, preVolcanicHeight - 5), easing);
                return;
            }
        }
        if (tuyaBiome.hasTuyas() && 1 - tuya.calculateEasing(x, z, tuyaBiome.getCenteredFeatureFrequency()) < 0.16f)
        {
            tuyaSurface(context, top, end, preVolcanicHeight);
            return;
        }
        context.setTuffRingBiome(tuffBiome);
        if (tuffSurface.buildSurface(context, top, end)) return;
        if (atollBiome.hasAtolls())
        {
            final String path = biome.key().identifier().getPath();
            final AtollSurfaceBuilder atoll = atollBuilders.computeIfAbsent(path,
                name -> new AtollSurfaceBuilder(seed, noiseSeeds.get("atoll:" + name)));
            context.setAtollData(atollBiome, rainfall, floor, preVolcanicHeight);
            if (atoll.buildSurface(context, top, end)) return;
        }
        if (stratovolcanoBiome.hasStratovolcanoes())
        {
            context.setStratovolcanoBiome(stratovolcanoBiome);
            final var variant = stratovolcano.getVolcanoVariant(stratovolcano.getCellularNoise().cell(x, z));
            final int oceanFloor = top == context.getSeaLevel() ? floor : top;
            if (variant != null && variant.buildSurface(context, oceanFloor, preVolcanicHeight, stratovolcano)) return;
        }
        String builder = SurfaceTypes.of(biome);
        if (biome == TFCBiomes.RIVER)
        {
            if (original.isShore()) builder = SurfaceTypes.of(original);
            else if (original.hasSandyRiverShores())
            {
                final SurfaceState topState = slope < 2 ? SurfaceState.TOP_GRASS_TO_GRAVEL
                    : slope < 5 ? SurfaceState.RIVER_SAND : SurfaceState.GRAVEL;
                NormalSurfaceBuilder.INSTANCE.buildSurface(context, floor, end, topState, SurfaceState.GRAVEL, SurfaceState.GRAVEL);
                return;
            }
            else builder = "NormalSurfaceBuilder.INSTANCE";
        }
        if (builder.startsWith("IceSheetSurfaceBuilder."))
        {
            final IceSheetSurfaceBuilder ice = iceBuilders.computeIfAbsent(builder, this::iceBuilder);
            ice.buildSurface(context, top, end);
            if (!context.shoreRequested()) return;
            builder = "ShoreAndOceanSurfaceBuilder.MOUNTAINS";
        }
        if (builder.startsWith("IceSheetShieldVolcanoSurfaceBuilder."))
        {
            final IceSheetShieldVolcanoSurfaceBuilder ice = iceVolcanoBuilders.computeIfAbsent(builder, type ->
                (type.endsWith(".ICE_SHEET") ? IceSheetShieldVolcanoSurfaceBuilder.ICE_SHEET : IceSheetShieldVolcanoSurfaceBuilder.GLACIATED).apply(seed));
            ice.buildSurface(context, top, end);
            if (!context.shoreRequested()) return;
            builder = "ShoreAndOceanSurfaceBuilder.OLD_SHIELD_VOLCANO";
        }
        if (builder.startsWith("ShieldVolcanoSurfaceBuilder."))
        {
            shield(builder).buildSurface(context, top, end);
            return;
        }
        if (builder.startsWith("ShoreAndOceanSurfaceBuilder."))
        {
            final String variant = builder.substring("ShoreAndOceanSurfaceBuilder.".length());
            final int tideLevel = (int) tide.noise(x, z);
            final int oceanFloor = top > context.getSeaLevel() ? top : floor;
            final int shoreHeight = variant.equals("SEA_CLIFFS") || variant.equals("MOUNTAINS")
                || variant.equals("VOLCANIC_MOUNTAINS") || variant.equals("ACTIVE_SHIELD_VOLCANO") ? 2 : 6;
            if (oceanFloor < tideLevel - 5 && variant.equals("OCEAN_RIDGE"))
            {
                final double distance = BiomeNoise.getOceanRidgeWarpedEdgeDistanceAndScale(x, z, seed.seed(), false).x;
                if (distance >= 50)
                {
                    final int ridgeEnd = (int) net.minecraft.util.Mth.clampedMap(distance, 50, 200, top, end);
                    NormalSurfaceBuilder.INSTANCE.buildSurface(context, floor, ridgeEnd, SurfaceState.OCEAN_MUD,
                        SurfaceState.OCEAN_MUD, SurfaceState.OCEAN_MUD, SurfaceState.OCEAN_MUD, SurfaceState.OCEAN_MUD);
                }
                frozenOcean.build(context, x, z, top, end, oceanFloor, temperature, random);
                return;
            }
            if (oceanFloor < tideLevel - 5)
            {
                NormalSurfaceBuilder.INSTANCE.buildSurface(context, floor, end, SurfaceState.OCEAN_MUD,
                    SurfaceState.OCEAN_MUD, SurfaceState.OCEAN_MUD, SurfaceState.OCEAN_MUD, SurfaceState.OCEAN_MUD);
                frozenOcean.build(context, x, z, top, end, oceanFloor, temperature, random);
                return;
            }
            if (oceanFloor <= tideLevel + shoreHeight)
            {
                if (variant.equals("OLD_SHIELD_VOLCANO"))
                {
                    shield("ShieldVolcanoSurfaceBuilder.SHORE").buildSurface(context, top, end);
                    frozenOcean.build(context, x, z, top, end, oceanFloor, temperature, random);
                    return;
                }
                final SurfaceState surface = switch (variant)
                {
                    case "SANDY" -> SurfaceState.SHORE_SAND;
                    case "FORCE_RARE_SAND" -> SurfaceState.RARE_SHORE_SAND;
                    case "GRAVELLY", "MOUNTAINS", "VOLCANIC_MOUNTAINS" -> SurfaceState.GRAVEL;
                    case "ROCKY_SHORE" -> SurfaceState.RAW;
                    default -> SurfaceState.SHORE_SURFACE;
                };
                final SurfaceState under = switch (variant)
                {
                    case "SANDY" -> SurfaceState.SHORE_SANDSTONE;
                    case "FORCE_RARE_SAND" -> SurfaceState.RARE_SHORE_SANDSTONE;
                    case "GRAVELLY", "MOUNTAINS", "VOLCANIC_MOUNTAINS", "ROCKY_SHORE" -> SurfaceState.RAW;
                    default -> SurfaceState.SHORE_UNDERLAYER;
                };
                NormalSurfaceBuilder.INSTANCE.buildSurface(context, floor, end, surface, surface, under, surface, surface);
                frozenOcean.build(context, x, z, top, end, oceanFloor, temperature, random);
                return;
            }
            if (variant.equals("OCEAN"))
            {
                NormalSurfaceBuilder.INSTANCE.buildSurface(context, floor, end, SurfaceState.OCEAN_MUD,
                    SurfaceState.OCEAN_MUD, SurfaceState.OCEAN_MUD, SurfaceState.OCEAN_MUD, SurfaceState.OCEAN_MUD);
                frozenOcean.build(context, x, z, top, end, oceanFloor, temperature, random);
                return;
            }
            if (variant.equals("OLD_SHIELD_VOLCANO") || variant.equals("ACTIVE_SHIELD_VOLCANO"))
            {
                shield(variant.equals("OLD_SHIELD_VOLCANO") ? "ShieldVolcanoSurfaceBuilder.ACTIVE" : "ShieldVolcanoSurfaceBuilder.DORMANT")
                    .buildSurface(context, top, end);
                frozenOcean.build(context, x, z, top, end, oceanFloor, temperature, random);
                return;
            }
            if (variant.equals("OCEAN_RIDGE") || variant.equals("ROCKY_SHORE"))
                NormalSurfaceBuilder.ROCKY.buildSurface(context, floor, end, SurfaceState.RAW, SurfaceState.RAW,
                    SurfaceState.RAW, SurfaceState.GRAVEL, SurfaceState.GRAVEL);
            else if (variant.equals("VOLCANIC_MOUNTAINS"))
                NormalSurfaceBuilder.ROCKY.buildSurface(context, floor, end, SurfaceState.VOLCANIC_TOP_GRASS_TO_LOCAL_GRAVEL,
                    SurfaceState.VOLCANIC_MID_DIRT_TO_LOCAL_GRAVEL, SurfaceState.VOLCANIC_MID_DIRT_TO_LOCAL_GRAVEL,
                    SurfaceState.GRAVEL, SurfaceState.GRAVEL);
            else NormalSurfaceBuilder.ROCKY.buildSurface(context, floor, end);
            frozenOcean.build(context, x, z, top, end, oceanFloor, temperature, random);
            return;
        }
        if (builder.startsWith("BadlandsSurfaceBuilder."))
        {
            final String type = builder, path = biome.key().identifier().getPath();
            final BadlandsSurfaceBuilder badlands = badlandsBuilders.computeIfAbsent(path, name -> {
                final boolean inverted = !type.endsWith(".NORMAL"), warped = type.endsWith(".WARPED");
                final int minDepth = type.endsWith(".HOODOOS") ? -7 : warped ? -20 : inverted ? -3 : -1;
                return new BadlandsSurfaceBuilder(inverted, warped, minDepth, new net.minecraft.world.level.levelgen.XoroshiroRandomSource(
                    noiseSeeds.get("badlands-first:" + name), noiseSeeds.get("badlands-second:" + name)));
            });
            badlands.buildSurface(context, top, end);
        }
        else if (builder.equals("LowlandsSurfaceBuilder.INSTANCE"))
        {
            final String path = biome.key().identifier().getPath();
            final Noise2D noise = surfaceNoises.computeIfAbsent(path, p -> new OpenSimplex2D(noiseSeeds.get(p)).octaves(2).spread(0.04f));
            final float value = (float) noise.noise(x, z) * 0.9f + random.nextFloat() * 0.1f;
            final SurfaceState mud = groundwater + rainfall < 130 ? SurfaceState.DRY_MUD : SurfaceState.MUD;
            NormalSurfaceBuilder.INSTANCE.buildSurface(context, floor, end,
                value < 0 ? SurfaceState.TOP_GRASS_TO_GRAVEL : mud, mud, SurfaceState.MID_DIRT_TO_GRAVEL,
                value > 0 ? SurfaceState.MID_DIRT_TO_GRAVEL : mud, mud);
        }
        else if (builder.equals("FlatsSurfaceBuilder.MUDDY") || builder.equals("FlatsSurfaceBuilder.SALTY"))
        {
            if (top < 66 && groundwater < 25)
                NormalSurfaceBuilder.INSTANCE.buildSurface(context, floor, end,
                    builder.endsWith("SALTY") ? SurfaceState.SALTED_EARTH : SurfaceState.DRY_MUD,
                    SurfaceState.DRY_MUD, SurfaceState.DRY_MUD, SurfaceState.MUD, SurfaceState.MUD);
            else
                NormalSurfaceBuilder.INSTANCE.buildSurface(context, floor, end, SurfaceState.TOP_GRASS_TO_SAND,
                    SurfaceState.MID_DIRT_TO_SAND, SurfaceState.UNDER_GRAVEL);
        }
        else if (builder.equals("PatternedGroundSurfaceBuilder.INSTANCE") && pattern.noise(x, z) * weight < -0.60)
        {
            NormalSurfaceBuilder.INSTANCE.buildSurface(context, floor, end, SurfaceState.MUD, SurfaceState.MUD,
                SurfaceState.GRAVEL, SurfaceState.MUD, SurfaceState.MUD);
        }
        else if (builder.equals("BurrenSurfaceBuilder.INSTANCE"))
        {
            final SurfaceState topState = burren.noise(x, z) + 0.3 * weight <= 0.40
                ? SurfaceState.TOP_GRASS_TO_GRAVEL : SurfaceState.SNOWY_RAW;
            NormalSurfaceBuilder.ROCKY.buildSurface(context, floor, end, topState, SurfaceState.RAW, SurfaceState.RAW);
        }
        else if (builder.equals("ShilinSurfaceBuilder.INSTANCE"))
        {
            final double value = shilin.noise(x, z);
            if (value > 0.18)
                NormalSurfaceBuilder.ROCKY.buildSurface(context, floor, end, SurfaceState.SNOWY_RAW, SurfaceState.RAW, SurfaceState.RAW);
            else if (value > 0.09)
                NormalSurfaceBuilder.ROCKY.buildSurface(context, floor, end, SurfaceState.SNOWY_GRAVEL, SurfaceState.GRAVEL, SurfaceState.GRAVEL);
            else NormalSurfaceBuilder.ROCKY.buildSurface(context, floor, end);
        }
        else if (builder.equals("StoneCirclesSurfaceBuilder.INSTANCE"))
        {
            if (circles.noise(x, z) * weight <= 0.60)
                NormalSurfaceBuilder.ROCKY.buildSurface(context, floor, end, SurfaceState.SNOWY_SAND_AND_GRAVEL, SurfaceState.SAND_AND_GRAVEL, SurfaceState.GRAVEL);
            else NormalSurfaceBuilder.ROCKY.buildSurface(context, floor, end, SurfaceState.SNOWY_COBBLE, SurfaceState.MORAINE, SurfaceState.GRAVEL);
        }
        else if (builder.equals("RockyPlateauSurfaceBuilder.INSTANCE"))
        {
            if (weight > 0.9 && top < 86 && groundwater == 0)
                NormalSurfaceBuilder.ROCKY.buildSurface(context, floor, end, SurfaceState.SALTED_EARTH, SurfaceState.DRY_MUD, SurfaceState.RAW);
            else if (top - 2 > plateau.noise(x, z))
                NormalSurfaceBuilder.ROCKY.buildSurface(context, floor, end, SurfaceState.RAW, SurfaceState.RAW, SurfaceState.RAW);
            else
                NormalSurfaceBuilder.ROCKY.buildSurface(context, floor, end, SurfaceState.TOP_GRASS_TO_SAND, SurfaceState.MID_DIRT_TO_SAND, SurfaceState.RAW);
        }
        else if (builder.equals("GrassyDunesSurfaceBuilder.INSTANCE"))
        {
            final String path = biome.key().identifier().getPath();
            final Noise2D noise = surfaceNoises.computeIfAbsent(path, p -> new OpenSimplex2D(noiseSeeds.get(p)).octaves(2)
                .scaled(context.getSeaLevel() + 8, context.getSeaLevel() + 14).spread(0.08f));
            context.setSlope(slope * (1 - weight));
            NormalSurfaceBuilder.INSTANCE.buildSurface(context, floor, end,
                top > noise.noise(x, z) && slope < 5 ? SurfaceState.TOP_GRASS_TO_SAND : SurfaceState.SNOWY_SAND,
                SurfaceState.SAND, SurfaceState.SAND, SurfaceState.SAND, SurfaceState.SAND);
        }
        else if (builder.equals("DuneSurfaceBuilder.INSTANCE"))
        {
            context.setSlope(slope * (1 - weight));
            NormalSurfaceBuilder.INSTANCE.buildSurface(context, floor, end, SurfaceState.SNOWY_SAND,
                SurfaceState.SAND, SurfaceState.SAND, SurfaceState.SAND, SurfaceState.SAND);
        }
        else if (builder.equals("NormalAlternateSurfaceBuilder.SANDY") || builder.equals("NormalAlternateSurfaceBuilder.SANDY_ROCKY"))
        {
            (builder.endsWith("SANDY_ROCKY") ? NormalSurfaceBuilder.ROCKY : NormalSurfaceBuilder.INSTANCE)
                .buildSurface(context, floor, end, SurfaceState.TOP_GRASS_TO_SAND, SurfaceState.MID_DIRT_TO_SAND, SurfaceState.UNDER_GRAVEL);
        }
        else if (builder.equals("SimpleSurfaceBuilder.ROCKY_VOLCANIC_SOIL") || builder.equals("SimpleSurfaceBuilder.VOLCANIC_SOIL"))
        {
            NormalSurfaceBuilder.ROCKY.buildSurface(context, floor, end, SurfaceState.VOLCANIC_TOP_GRASS_TO_LOCAL_GRAVEL,
                SurfaceState.VOLCANIC_MID_DIRT_TO_LOCAL_GRAVEL, SurfaceState.VOLCANIC_MID_DIRT_TO_LOCAL_GRAVEL, SurfaceState.GRAVEL, SurfaceState.GRAVEL);
        }
        else if (builder.equals("SimpleSurfaceBuilder.ROCKY_SHORE"))
        {
            NormalSurfaceBuilder.ROCKY.buildSurface(context, floor, end, SurfaceState.RAW, SurfaceState.RAW,
                SurfaceState.RAW, SurfaceState.GRAVEL, SurfaceState.GRAVEL);
        }
        else
        {
            (builder.equals("NormalSurfaceBuilder.ROCKY") ? NormalSurfaceBuilder.ROCKY : NormalSurfaceBuilder.INSTANCE)
                .buildSurface(context, floor, end);
        }
    }

    private static void cinderSurface(SurfaceBuilderContext context, int start, int end, float easing)
    {
        int depth = -1;
        for (int y = start; y >= end; y--)
        {
            final var state = context.getBlockState(y);
            if (state.isAir()) depth = -1;
            else if (context.isDefaultBlock(state))
            {
                if (depth == -1)
                {
                    depth = Math.clamp((int) (context.calculateAltitudeSlopeSurfaceDepth(y, 4) * (easing - 0.6f) / 0.4f), 2, 11);
                    context.setBlockState(y, SurfaceState.BASALT);
                }
                else if (depth > 0)
                {
                    depth--;
                    context.setBlockState(y, SurfaceState.BASALT);
                }
            }
        }
    }

    private static void tuyaSurface(SurfaceBuilderContext context, int start, int end, int preHeight)
    {
        int depth = -1;
        for (int y = start; y >= end; y--)
        {
            final var state = context.getBlockState(y);
            if (state.isAir()) depth = -1;
            else if (context.isDefaultBlock(state) && y > preHeight)
            {
                if (depth == -1)
                {
                    depth = 40;
                    context.setBlockState(y, SurfaceState.BASALT);
                }
                else if (depth > 0)
                {
                    depth--;
                    context.setBlockState(y, SurfaceState.BASALT);
                }
            }
        }
    }

    private ShieldVolcanoSurfaceBuilder shield(String type)
    {
        return shieldBuilders.computeIfAbsent(type, key -> switch (key)
        {
            case "ShieldVolcanoSurfaceBuilder.ACTIVE" -> ShieldVolcanoSurfaceBuilder.ACTIVE.apply(seed);
            case "ShieldVolcanoSurfaceBuilder.DORMANT" -> ShieldVolcanoSurfaceBuilder.DORMANT.apply(seed);
            case "ShieldVolcanoSurfaceBuilder.SHORE" -> ShieldVolcanoSurfaceBuilder.SHORE.apply(seed);
            default -> throw new IllegalArgumentException("Unknown shield surface builder: " + key);
        });
    }

    private IceSheetSurfaceBuilder iceBuilder(String type)
    {
        return switch (type)
        {
            case "IceSheetSurfaceBuilder.NORMAL" -> IceSheetSurfaceBuilder.NORMAL.apply(seed);
            case "IceSheetSurfaceBuilder.EDGE" -> IceSheetSurfaceBuilder.EDGE.apply(seed);
            case "IceSheetSurfaceBuilder.EDGE_LAKE" -> IceSheetSurfaceBuilder.EDGE_LAKE.apply(seed);
            case "IceSheetSurfaceBuilder.HIDDEN_LAKE" -> IceSheetSurfaceBuilder.HIDDEN_LAKE.apply(seed);
            case "IceSheetSurfaceBuilder.ICE_SHEET_MOUNTAINS" -> IceSheetSurfaceBuilder.ICE_SHEET_MOUNTAINS.apply(seed);
            case "IceSheetSurfaceBuilder.GLACIATED_MOUNTAINS" -> IceSheetSurfaceBuilder.GLACIATED_MOUNTAINS.apply(seed);
            case "IceSheetSurfaceBuilder.ICE_SHEET_VOLCANIC_MOUNTAINS" -> IceSheetSurfaceBuilder.ICE_SHEET_VOLCANIC_MOUNTAINS.apply(seed);
            case "IceSheetSurfaceBuilder.GLACIATED_VOLCANIC_MOUNTAINS" -> IceSheetSurfaceBuilder.GLACIATED_VOLCANIC_MOUNTAINS.apply(seed);
            case "IceSheetSurfaceBuilder.OCEANIC" -> IceSheetSurfaceBuilder.OCEANIC.apply(seed);
            case "IceSheetSurfaceBuilder.ICE_SHEET_OCEANIC_MOUNTAINS" -> IceSheetSurfaceBuilder.ICE_SHEET_OCEANIC_MOUNTAINS.apply(seed);
            case "IceSheetSurfaceBuilder.GLACIATED_OCEANIC_MOUNTAINS" -> IceSheetSurfaceBuilder.GLACIATED_OCEANIC_MOUNTAINS.apply(seed);
            case "IceSheetSurfaceBuilder.ICE_SHEET_VOLCANIC_OCEANIC_MOUNTAINS" -> IceSheetSurfaceBuilder.ICE_SHEET_VOLCANIC_OCEANIC_MOUNTAINS.apply(seed);
            case "IceSheetSurfaceBuilder.GLACIATED_VOLCANIC_OCEANIC_MOUNTAINS" -> IceSheetSurfaceBuilder.GLACIATED_VOLCANIC_OCEANIC_MOUNTAINS.apply(seed);
            default -> throw new IllegalArgumentException("Unknown ice surface builder: " + type);
        };
    }
}

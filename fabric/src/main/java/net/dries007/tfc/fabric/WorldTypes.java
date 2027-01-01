/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Optional;
import net.dries007.tfc.common.blocks.wood.BranchDirection;
import net.dries007.tfc.fabric.features.ChunkData;
import net.dries007.tfc.fabric.features.RockSettings;
import net.dries007.tfc.fabric.features.Support;
import net.dries007.tfc.fabric.features.TFCFeatures;
import net.dries007.tfc.fabric.util.Helpers;
import net.dries007.tfc.fabric.world.chunkdata.ForestType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** Every TFC world generation type, for data packs and other mods, and what those types need from the rest of the port. */
public final class WorldTypes
{
    public static final EnumProperty<BranchDirection> BRANCH = Wood.BRANCH;
    public static final Fluid SALT_WATER = RiverWater.SALT, RIVER_WATER = RiverWater.RIVER;

    static void register()
    {
        WorldgenPredicates.register();
        TFCPlacementModifiers.register();
        TFCFeatures.register();
        net.dries007.tfc.fabric.carver.TFCCarvers.register();
        net.dries007.tfc.fabric.density.TFCDensityFunctions.register();
        ClimateStructurePlacement.register();
    }

    public static Block block(String name) { return LFC.block(name); }
    public static Block saltWater() { return RiverWater.SALT_BLOCK; }
    public static boolean replaceable(BlockState state) { return ForestTrees.worldgenReplaceable(state); }
    public static BlockState fill(BlockState state, Fluid fluid) { return WorldgenPredicates.fill(state, fluid); }
    public static com.mojang.serialization.Codec<BlockState> stateCodec() { return WorldgenPredicates.STATE; }

    // Climate and rocks

    public static ChunkData chunkData(WorldGenLevel level, int x, int z)
    {
        final GeologyRegion region = Geology.region(level);
        final RegionEnvironments saved = new RegionEnvironments(level, region);
        return new ChunkData()
        {
            @Override public float getAverageSeaLevelTemp(BlockPos pos) { return Geology.climateAt(level, pos.getX(), pos.getZ()).temperature(); }
            @Override public float getAverageRainfall(BlockPos pos) { return Geology.climateAt(level, pos.getX(), pos.getZ()).rainfall(); }
            @Override public float getRainVariance(BlockPos pos) { return Geology.climateAt(level, pos.getX(), pos.getZ()).rainfallVariance(); }
            @Override public float getAverageGroundwater(BlockPos pos) { return Geology.averageGroundwater(level, pos.getX(), pos.getZ()); }
            @Override public ForestType getForestType() { return saved.forest(x, z); }
            @Override public RockSettings getSurfaceRock(int x, int z) { return rock(level, region, region.layers.column(region, x, z, 0, 0, 0)[0]); }
            @Override public RockSettings getRock(int x, int y, int z)
            {
                final ChunkAccess chunk = level.getChunk(x >> 4, z >> 4);
                final int top = GeneratedChunkData.surfaceHeight(chunk, x, z).orElseGet(() -> level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z));
                return rock(level, region, region.layers.column(region, x, z, top, y, y)[0]);
            }
        };
    }

    private record RegionEnvironments(WorldGenLevel level, GeologyRegion region)
    {
        ForestType forest(int x, int z)
        {
            final var generated = region.environment(x, z);
            final LegacyClimate legacy = LegacyClimate.loaded(level, x, z);
            return (legacy != null ? legacy.environment(generated) : GeneratedChunkData.loaded(level, x, z, generated).orElse(generated)).forestType();
        }
    }

    private static RockSettings rock(WorldGenLevel level, GeologyRegion region, GeologyLayers.Rock rock)
    {
        final Optional<Identifier> spike = region.settings == null ? Optional.of(LFC.id("rock/spike/" + rock.id()))
            : region.settings.rockLayerSettings().rocks().get(rock.id()).value().spike();
        return new RockSettings(rock.raw().getBlock(), rock.hardened().getBlock(), rock.gravel().getBlock(), rock.cobble().getBlock(),
            spike.flatMap(BuiltInRegistries.BLOCK::getOptional), Optional.ofNullable(rock.loose()).map(BlockState::getBlock),
            Optional.ofNullable(rock.mossy()).map(BlockState::getBlock));
    }

    /** The rock that this block is the raw or hardened form of, or null. */
    public static RockSettings rock(WorldGenLevel level, Block block)
    {
        final GeologyRegion region = Geology.region(level);
        final GeologyLayers.Rock rock = region.layers.rock(block);
        return rock != null && (rock.raw().is(block) || rock.hardened().is(block)) ? rock(level, region, rock) : null;
    }

    /** Null if this rock has no hardened form in the world's settings. */
    public static Block hardened(WorldGenLevel level, Block raw)
    {
        final BlockState state = Geology.region(level).layers.hardened(raw);
        return state == null ? null : state.getBlock();
    }

    public static float grassDensity(WorldGenLevel level)
    {
        final GeologySettings settings = Geology.region(level).settings;
        return settings == null ? GeologyRegion.SETTINGS.get("grass_density").getAsFloat() : settings.grassDensity();
    }

    public static boolean isSalt(Fluid fluid) { return fluid == RiverWater.SALT || fluid == RiverWater.FLOWING_SALT; }
    public static boolean northern(WorldGenLevel level, int z) { return ForestPlacement.getInNorthernHemisphere(z, temperatureScale(level)); }
    private static int temperatureScale(WorldGenLevel level)
    {
        final GeologySettings settings = Geology.region(level).settings;
        return settings == null ? GeologyRegion.SETTINGS.get("temperature_scale").getAsInt() : settings.temperatureScale();
    }
    public static net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate template(
        net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager manager, Identifier id) { return manager.get(id).orElseThrow(() -> new IllegalStateException("No structure " + id)); }

    public static boolean isTfc(ChunkGenerator generator) { return generator instanceof TFCChunkGenerator; }

    /** The monthly average furthest from the yearly one, as TFC's climate model gives it for a month factor of one. */
    public static float averageMonthlyTemperature(WorldGenLevel level, int z, int y, float average)
    {
        final int scale = temperatureScale(level);
        final float month = (northern(level, z) ? 1f : -1f)
            * (scale == 0 ? 0 : Helpers.triangle(-18f, 0f, 1f / (4f * scale), z - scale / 2));
        if (y > 63) return average - Math.clamp((y - 63f) * 0.16225f, 0f, 17.822f) + month;
        if (y > 0) return average + Mth.lerp(y / 63f, 0f, month);
        return Mth.lerp((y + 64f) / 64f, 15f, average);
    }

    // Blocks

    private static boolean has(Block block, String... names)
    {
        for (String name : names) if (block.getStateDefinition().getProperty(name) == null) return false;
        return true;
    }
    private static boolean hasPart(Block block, String value)
    {
        final var part = block.getStateDefinition().getProperty("part");
        return part != null && part.getValue(value).isPresent();
    }
    public static boolean isTFCTallGrassBlock(Block block) { return hasPart(block, "upper"); }
    public static boolean isTallWaterPlantBlock(Block block) { return hasPart(block, "upper") && has(block, "fluid"); }
    public static boolean isWildDoubleCropBlock(Block block) { return hasPart(block, "top"); }
    public static boolean isEpiphytePlantBlock(Block block) { return has(block, "facing"); }
    public static boolean isRotatableWaterPlantBlock(Block block) { return has(block, "facing", "fluid"); }
    public static boolean isKelpTreeFlowerBlock(Block block) { return block == LFC.block("plant/giant_kelp_flower"); }
    public static boolean isGrowingBranchingCactusBlock(Block block) { return block instanceof Saguaro.Head; }
    public static boolean isWildSpreadingCropBlock(Block block) { return block instanceof WildPlant.SpreadingCrop; }
    public static boolean isSpreadingBushBlock(Block block) { return has(block, "stage") && cane(block) != Blocks.AIR; }

    /** The block that grows sideways from a bush: the same name followed by _cane. */
    public static Block cane(Block bush) { return BuiltInRegistries.BLOCK.getOptional(BuiltInRegistries.BLOCK.getKey(bush).withSuffix("_cane")).orElse(Blocks.AIR); }

    public static void placeTwoHalves(Block block, LevelAccessor level, BlockPos pos, int flags, RandomSource random)
    {
        final boolean crop = isWildDoubleCropBlock(block);
        BlockState lower = Support.with(block.defaultBlockState(), "part", crop ? "bottom" : "lower");
        BlockState upper = Support.with(block.defaultBlockState(), "part", crop ? "top" : "upper");
        if (!crop && has(block, "fluid"))
        {
            final Fluid bottom = level.getFluidState(pos).getType();
            if (bottom == Fluids.EMPTY) return;
            lower = fill(lower, bottom);
            upper = fill(upper, level.getFluidState(pos.above()).getType());
            if (lower == null || upper == null) return;
        }
        else if (!crop && block.getStateDefinition().getProperty("age") instanceof IntegerProperty age)
        {
            final int max = age.getPossibleValues().getLast();
            final int value = max > 0 ? random.nextInt(max) + 1 : 0;
            lower = lower.setValue(age, value);
            upper = upper.setValue(age, value);
        }
        level.setBlock(pos, lower, flags);
        level.setBlock(pos.above(), upper, flags);
    }

    public static boolean growCactus(Block block, LevelAccessor level, BlockPos pos, int height) { return ((Saguaro.Head) block).growRecursively(level, pos, block.defaultBlockState(), height); }
    public static boolean growKelp(LevelAccessor level, BlockPos pos, RandomSource random, int seaLevel)
    { return level.getFluidState(pos).getType() == SALT_WATER && MarineVegetation.generate(level, pos, random, seaLevel); }

    /** Air if nothing holds the plant. */
    public static BlockState creep(WorldGenLevel level, BlockPos pos, BlockState state)
    {
        if (state.getBlock() instanceof WildPlant.Creeping creeping) return creeping.connections(level, pos, state);
        if (state.getBlock() instanceof AquaticReef reef)
        {
            final BlockState faces = reef.withFaces(level, pos, state);
            return AquaticReef.hasFace(faces) ? faces : Blocks.AIR.defaultBlockState();
        }
        boolean held = false;
        for (Direction side : Direction.values())
        {
            final BlockPos neighbor = pos.relative(side);
            final boolean ground = level.getBlockState(neighbor).isFaceSturdy(level, neighbor, side.getOpposite());
            state = Support.with(state, side.getSerializedName(), ground);
            held |= ground;
        }
        return held ? state : Blocks.AIR.defaultBlockState();
    }

    public static void placeCropFruit(Block crop, WorldGenLevel level, BlockPos pos)
    {
        final Block fruit = ((WildPlant.SpreadingCrop) crop).fruit();
        final BlockState state = fruit.defaultBlockState();
        level.setBlock(pos, state, 3);
        fruit.setPlacedBy(level.getLevel(), pos, state, null, new ItemStack(fruit));
    }
    public static BlockState connectCrop(Block crop, Direction direction) { return ((WildPlant.SpreadingCrop) crop).connect(crop.defaultBlockState(), direction); }

    /** A tree from world generation has had most of a year to grow. */
    public static void ageFruitTree(WorldGenLevel level, BlockPos pos)
    {
        if (!(level.getBlockEntity(pos) instanceof BerryData data)) return;
        data.tick -= 300L * CalendarDate.DAY;
        data.setChanged();
    }

    /** The block below grass, or null if this is not grass. */
    public static BlockState dirt(Block grass) { return SoilGrass.dirtBelow(grass); }
    /** What roots turn a grass or dirt block into, or null. */
    public static BlockState rooted(BlockState soil) { return SurfaceFeatures.rootedSoil(soil); }
    /** The original ILeavesBlock predicate excludes fallen leaf litter and vanilla leaves. */
    public static boolean isLeaves(BlockState state) { return Wood.isLeaves(state) || state.getBlock() instanceof BerryBranch.Leaves; }

    public static boolean slides(WorldGenLevel level, BlockState state) { return StoneRecipe.find(level.getLevel(), StoneRecipe.Kind.LANDSLIDE, state, null) != null; }

    public static boolean coral(String shape, WorldGenLevel level, RandomSource random, BlockPos pos)
    {
        return level.registryAccess().lookupOrThrow(Registries.BLOCK).getRandomElementOf(BlockTags.CORAL_BLOCKS, random).map(Holder::value)
            .map(block -> CoralWorldgen.place(shape, level, random, pos, block.defaultBlockState())).orElse(false);
    }

    public static boolean erode(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos) { return Erosion.erode(level, generator, random, pos); }

    private WorldTypes() {}
}

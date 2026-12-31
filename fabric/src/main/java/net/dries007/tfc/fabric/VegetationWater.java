/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.Heightmap;

final class VegetationWater
{
    static boolean place(WorldGenLevel level, BlockPos origin, RandomSource random, JsonObject pass)
    {
        final JsonObject config = pass.getAsJsonObject("feature").getAsJsonObject("config");
        final JsonObject inner = pass.getAsJsonObject("inner_feature");
        final String kind = inner.get("type").getAsString();
        final String reference = config.get("feature").getAsString().substring("tfc:".length());
        final String name = kind.equals("tfc:rotatable_water_plant") ? inner.getAsJsonObject("config").get("block").getAsString().substring(4)
            : reference.equals("plant/giant_kelp") ? "plant/giant_kelp_flower" : reference.equals("seaweed") ? "groundcover/seaweed" : reference;
        final Block block = LFC.block(name);
        final int tries = config.has("tries") ? config.get("tries").getAsInt() : 128;
        final int spread = (config.has("xz_spread") ? config.get("xz_spread").getAsInt() : 7) + 1;
        final int ySpread = (config.has("y_spread") ? config.get("y_spread").getAsInt() : 3) + 1;
        final var tidal = kind.equals("tfc:rotatable_water_plant")
            ? net.dries007.tfc.fabric.world.biome.BiomeNoise.shoreTideLevelNoise(net.dries007.tfc.fabric.world.Seed.of(level.getSeed())) : null;
        boolean placed = false;
        for (int i = 0; i < tries; i++)
        {
            final int x = origin.getX() + random.nextInt(spread) - random.nextInt(spread);
            random.nextInt(ySpread); random.nextInt(ySpread);
            final int z = origin.getZ() + random.nextInt(spread) - random.nextInt(spread);
            BlockPos at = origin.offset(x - origin.getX(), 0, z - origin.getZ());
            BlockState state = block.defaultBlockState();
            boolean valid = true;
            for (var value : pass.getAsJsonArray("inner_placement"))
            {
                final JsonObject modifier = value.getAsJsonObject();
                switch (modifier.get("type").getAsString())
                {
                    case "minecraft:heightmap" -> at = at.atY(level.getHeight(Heightmap.Types.valueOf(modifier.get("heightmap").getAsString()), x, z));
                    case "block_predicate_filter" -> {
                        final String predicate = modifier.getAsJsonObject("predicate").get("type").getAsString();
                        if (predicate.equals("tfc:air_or_empty_fluid"))
                        {
                            final BlockState current = level.getBlockState(at);
                            final var fluid = current.getFluidState();
                            valid = current.isAir() || !fluid.isEmpty() && current.getBlock() == fluid.getType().defaultFluidState().createLegacyBlock().getBlock();
                        }
                        else if (predicate.equals("tfc:replaceable")) valid=ForestTrees.worldgenReplaceable(level.getBlockState(at));
                        else if (predicate.equals("would_survive") || predicate.equals("tfc:would_survive_with_fluid"))
                        {
                            final var fluid = GroundFluidBlock.Content.of(level.getFluidState(at));
                            if (predicate.equals("tfc:would_survive_with_fluid"))
                                state = fluid == null ? null : property(state, "fluid", fluid.getSerializedName());
                            valid = state != null && state.canSurvive(level, at);
                        }
                        else if (predicate.equals("matching_blocks"))
                        {
                            final String actual = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(at).getBlock()).toString();
                            valid = false;
                            for (var candidate : modifier.getAsJsonObject("predicate").getAsJsonArray("blocks"))
                                if (actual.equals(candidate.getAsString())) { valid = true; break; }
                        }
                        else throw new IllegalStateException("Unsupported aquatic predicate: " + predicate);
                    }
                    case "tfc:no_solid_neighbors" -> {
                        final var snow = TagKey.create(Registries.BLOCK, LFC.id("can_be_snow_piled"));
                        for (Direction dir : Direction.Plane.HORIZONTAL)
                        {
                            final BlockState neighbor = level.getBlockState(at.relative(dir));
                            if (!ForestTrees.worldgenReplaceable(neighbor) && !neighbor.is(snow)) { valid = false; break; }
                        }
                    }
                    case "tfc:intertidal" -> {
                        final int diff=(int)(at.getY()-tidal.noise(at.getX(),at.getZ()));
                        final int min=modifier.has("min_elevation")?modifier.get("min_elevation").getAsInt():-64;
                        final int max=modifier.has("max_elevation")?modifier.get("max_elevation").getAsInt():320;
                        valid=diff>=min && diff<=max;
                    }
                    case "tfc:shallow_water" -> {
                        final int min = modifier.has("min_depth") ? modifier.get("min_depth").getAsInt() : 0;
                        final int max = modifier.get("max_depth").getAsInt();
                        valid = shallow(level, at, random, min, max);
                    }
                    default -> throw new IllegalStateException("Unsupported aquatic placement: " + modifier.get("type"));
                }
                if (!valid) break;
            }
            if (!valid) continue;
            if (kind.equals("tfc:branching_cactus"))
            {
                placed |= ((Saguaro.Head)block).growRecursively(level,at,state,8);
            }
            else if (kind.equals("tfc:rotatable_water_plant"))
            {
                final BlockPos target=at.above(random.nextInt(12));
                if(!ForestTrees.worldgenReplaceable(level.getBlockState(target)))continue;
                for(Direction direction:Direction.allShuffled(random))
                {
                    BlockState candidate=state.setValue(BlockStateProperties.FACING,direction);
                    if(!candidate.canSurvive(level,target))continue;
                    final var fluid=GroundFluidBlock.Content.of(level.getFluidState(target));
                    if(fluid==GroundFluidBlock.Content.EMPTY || fluid==GroundFluidBlock.Content.SALT_WATER)
                    { level.setBlock(target,candidate.setValue(AquaticAnemone.FLUID,fluid).setValue(BlockStateProperties.OPEN,fluid==GroundFluidBlock.Content.SALT_WATER),2);placed=true;break; }
                }
            }
            else if (kind.equals("tfc:epiphyte_plant"))
            {
                at = at.above(random.nextInt(12));
                if (!ForestTrees.worldgenReplaceable(level.getBlockState(at))) continue;
                for (Direction direction : Direction.Plane.HORIZONTAL)
                {
                    final BlockState facing = state.setValue(BlockStateProperties.HORIZONTAL_FACING, direction);
                    if (facing.canSurvive(level, at)) { level.setBlock(at, facing, 2); placed = true; break; }
                }
            }
            else if (kind.equals("tfc:emergent_plant"))
            {
                if (!level.getFluidState(at.above()).isEmpty()) continue;
                final BlockState current = level.getBlockState(at);
                final BlockState above = level.getBlockState(at.above());
                if ((!current.isAir() && !current.canBeReplaced()) || (!above.isAir() && !above.canBeReplaced())) continue;
                final var content = GroundFluidBlock.Content.of(level.getFluidState(at));
                if (content == null || content == GroundFluidBlock.Content.EMPTY) continue;
                state = property(state, "fluid", content.getSerializedName());
                final BlockState upper = property(property(block.defaultBlockState(), "part", "upper"), "fluid", "empty");
                if (state != null && upper != null)
                {
                    level.setBlock(at, state, 2);
                    level.setBlock(at.above(), upper, 2);
                    placed = true;
                }
            }
            else if (kind.equals("tfc:submerged_tall_plant"))
            {
                final var bottom = level.getFluidState(at);
                final var top = level.getFluidState(at.above());
                if (bottom.getType() == top.getType() && ForestTrees.worldgenReplaceable(level.getBlockState(at))
                    && ForestTrees.worldgenReplaceable(level.getBlockState(at.above())))
                {
                    final var a = GroundFluidBlock.Content.of(bottom);
                    final var b = GroundFluidBlock.Content.of(top);
                    final BlockState lower = a == null ? null : property(property(block.defaultBlockState(), "part", "lower"), "fluid", a.getSerializedName());
                    final BlockState upper = b == null ? null : property(property(block.defaultBlockState(), "part", "upper"), "fluid", b.getSerializedName());
                    if (lower != null && upper != null)
                    {
                        level.setBlock(at, lower, 2);
                        level.setBlock(at.above(), upper, 2);
                    }
                }
                placed = true; // The source feature reports success even if its two blocks could not be placed.
            }
            else if (kind.equals("tfc:block_with_fluid") || kind.equals("minecraft:simple_block"))
            {
                if (state.hasProperty(BlockStateProperties.AGE_3))
                {
                    final JsonObject provider = inner.getAsJsonObject("config").getAsJsonObject("to_place");
                    final boolean randomAge = provider.has("type") && provider.get("type").getAsString().equals("tfc:random_property");
                    state = state.setValue(BlockStateProperties.AGE_3, randomAge ? random.nextInt(4) : 1);
                }
                placed |= level.setBlock(at, state, 2);
            }
            else if (kind.equals("tfc:kelp_tree"))
            {
                final int seaLevel = level.getLevel().getChunkSource().getGenerator().getSeaLevel() - random.nextInt(6);
                placed |= MarineVegetation.generate(level, at, random, seaLevel);
            }
            else throw new IllegalStateException("Unsupported aquatic feature: " + kind);
        }
        return placed;
    }

    static boolean shallow(WorldGenLevel level, BlockPos pos, RandomSource random, int min, int max)
    {
        for (int i = 0; i < max; i++)
        {
            pos = pos.below();
            if (!level.getFluidState(pos).is(FluidTags.WATER))
                return i >= min && random.nextFloat() > (double) i / max;
        }
        return false;
    }

    private static BlockState property(BlockState state, String name, String value)
    {
        if (state == null) return null;
        final Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
        return property == null ? null : set(state, property, value);
    }

    private static <T extends Comparable<T>> BlockState set(BlockState state, Property<T> property, String value)
    {
        final var parsed = property.getValue(value);
        return parsed.isPresent() ? state.setValue(property, parsed.get()) : null;
    }
}

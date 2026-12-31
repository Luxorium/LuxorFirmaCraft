/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.Set;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.jspecify.annotations.Nullable;

/**
 * Shader packs decide what is water, what sways and what glows from a list of vanilla block names. This finds the vanilla
 * counterpart of a TFC block, so that any pack treats it alike. Blocks that a pack lists itself are left as the pack has them.
 */
public final class ShaderBlocks
{
    private static final Set<String> WOODS = Set.of("acacia", "birch", "mangrove", "spruce");
    private static final Set<String> STONES = Set.of("granite", "diorite", "andesite", "basalt");
    private static final Set<String> SHAPES = Set.of("slab", "stairs", "wall");
    private static final Set<String> FLOATING = Set.of("lotus", "duckweed", "green_algae", "white_water_lily", "purple_water_lily",
        "yellow_water_lily", "sargassum", "pistia", "red_algae", "water_canna");
    private static final Set<String> STILL = Set.of("anemone_green", "anemone_purple", "anemone_large_orange", "anemone_large_purple",
        "starfish", "mussels", "barnacles", "cobblestone_lichen", "saguaro", "saguaro_plant", "saguaro_fruit", "barrel_cactus",
        "prickly_pear", "prickly_pear_purple", "silken_pincushion_cactus", "golden_bamboo", "dead_banana_plant");

    /** @return The number of block states that were added. */
    public static int addTo(@Nullable Object2IntMap<BlockState> ids)
    {
        if (ids == null || ids.isEmpty()) return 0;
        int added = 0;
        for (Block block : BuiltInRegistries.BLOCK)
        {
            final Identifier id = BuiltInRegistries.BLOCK.getKey(block);
            if (!id.getNamespace().equals(LFC.MOD_ID)) continue;
            if (block.getStateDefinition().getPossibleStates().stream().anyMatch(ids::containsKey)) continue;
            for (BlockState state : block.getStateDefinition().getPossibleStates())
            {
                final BlockState like = counterpart(id.getPath(), state);
                if (like != null && ids.containsKey(like))
                {
                    ids.put(state, ids.getInt(like));
                    added++;
                }
            }
        }
        return added;
    }

    /** @return The vanilla state that a pack should treat this one as, or {@code null} if there is no good match. */
    public static @Nullable BlockState counterpart(String path, BlockState state)
    {
        final String name = name(path, state);
        if (name == null) return null;
        final Block block = BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(name)).orElse(null);
        if (block == null) return null;
        BlockState like = block.defaultBlockState();
        for (Property<?> property : like.getProperties())
        {
            final String value = switch (property.getName())
            {
                case "waterlogged" -> Boolean.toString(!state.getFluidState().isEmpty());
                case "half" -> value(state, "half") == null ? value(state, "part") : value(state, "half");
                default -> value(state, property.getName());
            };
            if (value != null) like = with(like, property, value);
        }
        return like;
    }

    private static @Nullable String name(String path, BlockState state)
    {
        final String[] parts = path.split("/");
        final String kind = parts[0], last = parts[parts.length - 1];
        return switch (kind)
        {
            case "fluid" -> parts.length == 3 ? "lava" : WaterJoins.isWater(state.getFluidState().getType()) ? "water" : null;
            case "freshwater_bubble_column", "saltwater_bubble_column", "spring_water_bubble_column" -> "water";
            case "wood" -> wood(parts[1], last, state);
            case "plant" -> parts.length == 3 ? "flower_pot" : plant(last, state);
            case "crop", "wild_crop", "dead_crop" -> tall(state, "wheat");
            case "grass", "clay_grass", "kaolin_clay_grass", "peat_grass" -> "grass_block";
            case "dirt", "clay_duff", "duff", "coarse_dirt", "rooted_dirt", "peat" -> "dirt";
            case "clay" -> "clay";
            case "farmland" -> "farmland";
            case "grass_path" -> "dirt_path";
            case "mud" -> "mud";
            case "muddy_roots" -> "muddy_mangrove_roots";
            case "mud_bricks" -> shaped(last, "mud_bricks", "mud_brick");
            case "sand" -> last.equals("red") ? "red_sand" : "sand";
            case "raw_sandstone", "cut_sandstone", "smooth_sandstone" -> shaped(last, "sandstone", "sandstone");
            case "deposit" -> "gravel";
            case "rock" -> rock(parts[1], last);
            case "metal" -> metal(parts[1], last, state);
            case "torch", "wall_torch", "jack_o_lantern", "candle_cake" -> path.indexOf('/') < 0 ? kind : "candle_cake";
            case "candle" -> parts.length == 1 ? "candle" : last + "_candle";
            case "molten" -> isTrue(state, "lit") ? "lava" : null;
            case "firepit", "grill", "pot", "stove", "stove_pot" -> isTrue(state, "lit") ? "campfire" : null;
            case "sea_ice" -> "ice";
            case "snow_pile" -> "snow";
            case "sea_pickle" -> "sea_pickle";
            case "poured_glass" -> "glass";
            case "pumpkin", "melon" -> kind;
            default -> kind.endsWith("_poured_glass") && !kind.startsWith("hot") ? kind.replace("_poured", "_stained") : null;
        };
    }

    private static @Nullable String wood(String kind, String last, BlockState state)
    {
        final String metalFree = last.replaceAll("_(slab|stairs)$", "");
        final String wood = WOODS.contains(metalFree) ? metalFree : "oak";
        return switch (kind)
        {
            case "leaves" -> wood + "_leaves";
            case "sapling" -> wood.equals("mangrove") ? "oak_sapling" : wood + "_sapling";
            case "potted_sapling" -> "flower_pot";
            case "log", "wood" -> wood + "_" + kind;
            case "stripped_log", "stripped_wood" -> "stripped_" + wood + "_" + kind.substring(9);
            case "planks" -> shaped(last, wood + "_planks", wood);
            case "door", "trapdoor", "fence", "fence_gate", "button", "pressure_plate" -> wood + "_" + kind;
            case "log_fence" -> wood + "_fence";
            case "sign", "wall_sign", "hanging_sign", "wall_hanging_sign" -> wood + "_" + kind;
            case "chest", "trapped_chest", "bookshelf", "lectern", "loom" -> kind;
            case "workbench" -> "crafting_table";
            default -> null;
        };
    }

    private static @Nullable String plant(String plant, BlockState state)
    {
        if (STILL.contains(plant) || plant.endsWith("_branch") || plant.endsWith("_krummholz")) return null;
        if (plant.endsWith("_leaves")) return "oak_leaves";
        if (plant.endsWith("_sapling")) return "oak_sapling";
        if (FLOATING.contains(plant)) return "lily_pad";
        if (plant.contains("kelp")) return plant.endsWith("_plant") ? "kelp_plant" : plant.endsWith("_flower") ? null : "kelp";
        if (plant.contains("vine") || plant.equals("ivy")) return "vine";
        // Plants that stand in water sway with it, unless their top half is out in the wind.
        if (!state.getFluidState().isEmpty()) return value(state, "part") == null ? "seagrass" : "tall_seagrass";
        if (plant.endsWith("_plant")) return null;
        return tall(state, "short_grass");
    }

    private static @Nullable String rock(String kind, String last)
    {
        final int split = last.lastIndexOf('_');
        final String rock = split > 0 && SHAPES.contains(last.substring(split + 1)) ? last.substring(0, split) : last;
        final String raw = STONES.contains(rock) ? rock : "stone";
        return switch (kind)
        {
            // Only some of the vanilla stones come in every shape.
            case "raw", "hardened" -> raw.equals("basalt") || last.equals("stone_wall") ? "stone" : last.equals(rock) ? raw
                : raw.equals("stone") && last.endsWith("_wall") ? "cobblestone_wall" : raw + last.substring(split);
            case "smooth" -> last.endsWith("_wall") ? "cobblestone_wall" : shaped(last, "smooth_stone", "stone");
            case "cobble" -> shaped(last, "cobblestone", "cobblestone");
            case "mossy_cobble" -> shaped(last, "mossy_cobblestone", "mossy_cobblestone");
            case "bricks" -> shaped(last, "stone_bricks", "stone_brick");
            case "cracked_bricks" -> shaped(last, "cracked_stone_bricks", "stone_brick");
            case "mossy_bricks" -> shaped(last, "mossy_stone_bricks", "mossy_stone_brick");
            case "chiseled" -> "chiseled_stone_bricks";
            case "gravel" -> "gravel";
            case "magma" -> "magma_block";
            case "button", "pressure_plate" -> "stone_" + kind;
            default -> null;
        };
    }

    private static @Nullable String metal(String kind, String last, BlockState state)
    {
        return switch (kind)
        {
            case "block" -> last.endsWith("_slab") || last.endsWith("_stairs") ? null : last.equals("gold") ? "gold_block" : last.equals("copper") ? "copper_block" : "iron_block";
            case "bars" -> "iron_bars";
            case "chain" -> "iron_chain";
            case "trapdoor" -> "iron_trapdoor";
            case "anvil" -> "anvil";
            case "lamp" -> isTrue(state, "lit") ? "lantern" : null;
            default -> null;
        };
    }

    private static String tall(BlockState state, String low)
    {
        return value(state, "part") == null ? low : "tall_grass";
    }

    private static String shaped(String last, String full, String base)
    {
        final String shape = last.substring(last.lastIndexOf('_') + 1);
        return last.indexOf('_') >= 0 && SHAPES.contains(shape) ? base + "_" + shape : full;
    }

    private static boolean isTrue(BlockState state, String name)
    {
        return "true".equals(value(state, name));
    }

    private static @Nullable String value(BlockState state, String name)
    {
        for (Property<?> property : state.getProperties())
            if (property.getName().equals(name)) return valueName(state, property);
        return null;
    }

    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> property)
    {
        return property.getName(state.getValue(property));
    }

    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value)
    {
        return property.getValue(value).map(v -> state.setValue(property, v)).orElse(state);
    }
}

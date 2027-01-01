/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;

final class TFCTags
{
    static final class Blocks
    {
        static final TagKey<Block> BUSH_PLANTABLE_ON = tag("bush_plantable_on"), CANCELS_FLOOD_FILL_LAKE = tag("cancels_flood_fill_lake"),
            COLD_OCEAN_BLOCKS = tag("cold_ocean_blocks"), GRASS = tag("grass"), GRASS_PLANTABLE_ON = tag("grass_plantable_on"),
            KAOLIN_CLAY_REPLACEABLE = tag("kaolin_clay_replaceable"), POWDER_SNOW_REPLACEABLE = tag("powder_snow_replaceable"),
            SEA_BUSH_PLANTABLE_ON = tag("sea_bush_plantable_on"), SEA_STACK_ROCKS = tag("sea_stack_rocks"),
            SPREADING_FRUIT_GROWS_ON = tag("spreading_fruit_grows_on"), TIDE_POOL_BLOCKS = tag("tide_pool_blocks"), TREE_GROWS_ON = tag("tree_grows_on"),
            STONES = common("stones"), GRAVELS = common("gravels");
        private static TagKey<Block> tag(String name) { return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("tfc", name)); }
        private static TagKey<Block> common(String name) { return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", name)); }
    }
    static final class Fluids
    {
        static final TagKey<Fluid> ANY_INFINITE_WATER = TagKey.create(Registries.FLUID, Identifier.fromNamespaceAndPath("tfc", "any_infinite_water"));
    }
    private TFCTags() {}
}

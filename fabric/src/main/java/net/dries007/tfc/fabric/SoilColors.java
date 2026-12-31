/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.world.level.block.Block;

final class SoilColors
{
    static void register()
    {
        final List<Block> blocks = new ArrayList<>();
        for (String variant : Soils.VARIANTS)
        {
            blocks.add(LFC.block("grass/" + variant));
            blocks.add(LFC.block("clay_grass/" + variant));
        }
        blocks.add(LFC.block("kaolin_clay_grass"));
        BlockColorRegistry.register(List.of(BlockTintSources.constant(-1), BlockTintSources.grass()), blocks.toArray(Block[]::new));
    }
}

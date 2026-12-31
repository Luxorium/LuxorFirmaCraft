/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.world.level.block.Block;

final class VegetationColors
{
    static void register()
    {
        final var colors = Geology.template("vegetation").getAsJsonObject("land_tints");
        final Block[] grass = colors.getAsJsonArray("grass").asList().stream().map(e -> LFC.block(e.getAsString())).toArray(Block[]::new);
        final Block[] foliage = colors.getAsJsonArray("foliage").asList().stream().map(e -> LFC.block(e.getAsString())).toArray(Block[]::new);
        BlockColorRegistry.register(List.of(BlockTintSources.grass()), grass);
        BlockColorRegistry.register(List.of(BlockTintSources.foliage()), foliage);
    }
}

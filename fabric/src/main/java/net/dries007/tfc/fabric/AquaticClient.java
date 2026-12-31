/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.world.level.block.Block;

final class AquaticClient
{
    static void register()
    {
        final List<String> tinted = List.of("arrowhead", "bur_reed", "cattail", "pickerelweed", "duckweed", "lotus",
            "sago", "gutweed", "phragmite", "pistia", "sea_lavender", "water_taro", "white_water_lily", "purple_water_lily", "yellow_water_lily");
        final Block[] blocks = tinted.stream().map(name -> LFC.block("plant/" + name)).toArray(Block[]::new);
        BlockColorRegistry.register(List.of(BlockTintSources.grass()), blocks);
    }
}

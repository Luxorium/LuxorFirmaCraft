/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;

public final class RiverColors
{
    public static void register()
    {
        final FluidModel.Unbaked water = new FluidModel.Unbaked(material("water_still"), material("water_flow"),
            material("water_overlay"), BlockTintSources.water());
        FluidRenderingRegistry.register(RiverWater.RIVER, water);
        FluidRenderingRegistry.register(RiverWater.SALT, water);
        FluidRenderingRegistry.register(RiverWater.FLOWING_SALT, water);
        // Distant Horizons and other mods look up the color of the block instead of the fluid, as vanilla water has both.
        BlockColorRegistry.register(List.of(BlockTintSources.water()), RiverWater.RIVER_BLOCK, RiverWater.SALT_BLOCK);
    }

    private static Material material(String name)
    {
        return new Material(Identifier.withDefaultNamespace("block/" + name));
    }
}

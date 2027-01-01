/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;

public final class LiquidClient
{
    public static void register()
    {
        FluidRenderingRegistry.setBlockTransparency(WeatherPiles.ice(), true);
        final Material still = material("water_still"), flow = material("water_flow"), overlay = material("water_overlay");
        for (var entry : Liquids.ENTRIES)
        {
            final var tint = entry.definition().name().equals("spring_water") ? BlockTintSources.constant(0xff4ecbd7) : BlockTintSources.constant(entry.definition().color());
            final var model = new FluidModel.Unbaked(still, flow, overlay, tint);
            FluidRenderingRegistry.register(entry.still(), model);
            FluidRenderingRegistry.register(entry.flowing(), model);
            FluidRenderingRegistry.setBlockTransparency(entry.block(), entry.definition().translucent());
            BlockColorRegistry.register(List.of(tint), entry.block());
        }
        // Another mod may provide milk, along with its own appearance.
        if (Liquids.ownsMilk())
            FluidRenderingRegistry.register(Liquids.MILK, new FluidModel.Unbaked(still, flow, overlay, BlockTintSources.constant(0xfffffbe8)));
    }
    private static Material material(String name) { return new Material(Identifier.withDefaultNamespace("block/" + name)); }
}

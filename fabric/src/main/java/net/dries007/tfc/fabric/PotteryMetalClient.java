/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;

final class PotteryMetalClient
{
    static void register()
    {
        final Material still = new Material(LFC.id("block/molten_still"));
        final Material flow = new Material(LFC.id("block/molten_flow"));
        for (var entry : PotteryMetalFluids.ENTRIES)
        {
            final var model = new FluidModel.Unbaked(still, flow, null, BlockTintSources.constant(color(entry.name())));
            FluidRenderingRegistry.register(entry.still(), model);
            FluidRenderingRegistry.register(entry.flowing(), model);
        }
    }

    static int color(String name)
    {
        return switch (name)
        {
            case "bismuth" -> 0xFF486B72;
            case "bismuth_bronze" -> 0xFF418E4F;
            case "black_bronze" -> 0xFF3B2636;
            case "bronze" -> 0xFF96892E;
            case "brass" -> 0xFF7C5E33;
            case "copper" -> 0xFFB64027;
            case "gold" -> 0xFFDCBF1B;
            case "nickel" -> 0xFF4E4E3C;
            case "rose_gold" -> 0xFFEB7137;
            case "silver" -> 0xFF949495;
            case "tin" -> 0xFF90A4BB;
            case "zinc" -> 0xFFBBB9C4;
            case "sterling_silver" -> 0xFFAC927B;
            case "wrought_iron" -> 0xFF989897;
            case "cast_iron" -> 0xFF989897;
            case "pig_iron" -> 0xFF6A595C;
            case "steel" -> 0xFF5F5F5F;
            case "black_steel" -> 0xFF111111;
            case "blue_steel" -> 0xFF2D5596;
            case "red_steel" -> 0xFF700503;
            case "weak_steel" -> 0xFF111111;
            case "weak_blue_steel" -> 0xFF2D5596;
            case "weak_red_steel" -> 0xFF700503;
            case "high_carbon_steel" -> 0xFF5F5F5F;
            case "high_carbon_black_steel" -> 0xFF111111;
            case "high_carbon_blue_steel" -> 0xFF2D5596;
            case "high_carbon_red_steel" -> 0xFF700503;
            case "unknown" -> 0xFF2F2B27;
            default -> 0xFF2F2B27;
        };
    }
}

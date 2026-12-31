/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.minecraft.world.item.Item;

final class GlassBottles
{
    static void register()
    {
        final Item silica = LFC.item("silica_glass_bottle", p -> new GlassBottle(p, "silica_glass_bottle", 500, 0.005f));
        final Item hematitic = LFC.item("hematitic_glass_bottle", p -> new GlassBottle(p, "hematitic_glass_bottle", 400, 0.02f));
        final Item olivine = LFC.item("olivine_glass_bottle", p -> new GlassBottle(p, "olivine_glass_bottle", 400, 0.01f));
        final Item volcanic = LFC.item("volcanic_glass_bottle", p -> new GlassBottle(p, "volcanic_glass_bottle", 400, 0.04f));
        LFC.item("empty_jar", Item::new);
        FluidStorage.ITEM.registerForItems((stack, context) -> new JugFluidStorage(context, stack.getItem()), silica, hematitic, olivine, volcanic);
    }
    private GlassBottles() {}
}

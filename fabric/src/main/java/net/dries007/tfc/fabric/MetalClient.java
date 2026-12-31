/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;

final class MetalClient
{
    static void register()
    {
        ItemTooltipCallback.EVENT.register((stack, context, flag, tooltip) -> {
            ItemSizeManager.addTooltipInfo(stack, tooltip);
            final HeatComponent heat = stack.get(HeatComponent.TYPE);
            final var level = Minecraft.getInstance().level;
            if (heat != null && level != null && heat.heatCapacity() > 0)
            {
                final float temperature = heat.temperature(level.getGameTime());
                if (temperature > 0)
                {
                    final var text = Component.translatable("tfc.tooltip.temperature_celsius", (int) temperature);
                    final Metals.Heat info = Metals.heat(stack);
                    if (info != null && info.weldingTemperature() > 0 && temperature >= info.weldingTemperature())
                        text.append(Component.translatable("tfc.tooltip.welding"));
                    else if (info != null && info.forgingTemperature() > 0 && temperature >= info.forgingTemperature())
                        text.append(Component.translatable("tfc.tooltip.forging"));
                    tooltip.add(text);
                }
            }
            final Metals.Melt melt = Metals.melt(stack);
            if (melt != null)
            {
                tooltip.add(Component.translatable("tfc.tooltip.melts_into",
                    Component.translatable("tfc.tooltip.fluid_units_of", melt.amount() * stack.getCount(),
                        Component.translatable("fluid.tfc.metal." + melt.metal())),
                    Component.translatable("tfc.tooltip.temperature_celsius", (int) melt.temperature())));
            }
        });
    }
}

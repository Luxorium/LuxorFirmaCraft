/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;

final class ForgingBonusClient
{
    static void register()
    {
        ItemTooltipCallback.EVENT.register((stack, context, flag, tooltip) -> {
            var text = ForgingBonus.tooltip(stack);
            if (text != null) tooltip.add(text);
        });
    }
}

/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.dries007.tfc.fabric.config.TFCConfig;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

final class OreProspectingClient
{
    static void register()
    {
        ClientPlayNetworking.registerGlobalReceiver(OreProspecting.Result.TYPE, (result, context) -> {
            if (TFCConfig.CLIENT.sendProspectResultsToActionbar.get()) context.player().sendOverlayMessage(result.text());
            else context.player().sendSystemMessage(result.text());
        });
        ItemTooltipCallback.EVENT.register((stack, context, flag, tooltip) -> {
            if (flag.isAdvanced() && stack.getItem() instanceof OreProspecting tool)
            {
                tooltip.add(Component.translatable("tfc.tooltip.propick.accuracy", tool.accuracy()).withStyle(ChatFormatting.GRAY));
            }
        });
    }
}

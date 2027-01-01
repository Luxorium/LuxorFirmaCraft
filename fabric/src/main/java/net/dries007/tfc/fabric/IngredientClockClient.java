/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.client.Minecraft;

final class IngredientClockClient
{
    static void register()
    {
        IngredientClock.client(() -> {
            var mc = Minecraft.getInstance();
            if (!mc.isSameThread() || mc.player == null || mc.level == null) return null;
            var tick = ((AttachmentTarget) mc.player).getAttached(Survival.FOOD_CLOCK);
            return tick == null ? null : new IngredientClock.Reading(tick, FoodDecayConfig.forPlayer(mc.player));
        });
    }
    private IngredientClockClient() {}
}

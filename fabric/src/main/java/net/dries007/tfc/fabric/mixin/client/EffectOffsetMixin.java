/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin.client;

import net.dries007.tfc.fabric.SurvivalHudConfig;
import net.minecraft.client.gui.screens.inventory.EffectsInInventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** Status effects start to the right of the inventory tabs. */
@Mixin(EffectsInInventory.class)
abstract class EffectOffsetMixin
{
    @ModifyConstant(method = "extractRenderState", constant = @Constant(intValue = 2, ordinal = 0))
    private int lfc$tabs(int gap) { return gap + SurvivalHudConfig.effectOffset(); }
}

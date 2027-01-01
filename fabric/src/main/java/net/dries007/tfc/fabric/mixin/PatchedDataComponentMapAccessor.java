/* Adapted from TerraFirmaCraft, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.PatchedDataComponentMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PatchedDataComponentMap.class)
interface PatchedDataComponentMapAccessor
{
    @Accessor("prototype")
    DataComponentMap tfc$prototype();
}

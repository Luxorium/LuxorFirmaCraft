/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.animal.camel.Camel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Camel.class)
public interface CamelAccessor
{
    @Invoker("getBodyAnchorAnimationYOffset")
    double tfc$bodyOffset(boolean driver, float partialTick, EntityDimensions dimensions, float scale);
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.world.entity.animal.feline.Ocelot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Ocelot.class)
public interface OcelotAccess
{
    @Invoker("isTrusting") boolean tfc$isTrusting();
    @Invoker("setTrusting") void tfc$setTrusting(boolean trusting);
}

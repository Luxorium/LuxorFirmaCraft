/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin.client;

import net.minecraft.client.particle.BreakingItemParticle;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BreakingItemParticle.ItemParticleProvider.class)
interface ParticleItemProviderAccess
{
    @Accessor("scratchRenderState") ItemStackRenderState tfc$scratchRenderState();
}

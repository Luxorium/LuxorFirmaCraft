/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric.mixin.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.BreakingItemParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BreakingItemParticle.Provider.class)
abstract class BreakingItemTintMixin
{
    @Inject(method = "createParticle(Lnet/minecraft/core/particles/ItemParticleOption;Lnet/minecraft/client/multiplayer/ClientLevel;DDDDDDLnet/minecraft/util/RandomSource;)Lnet/minecraft/client/particle/Particle;", at = @At("RETURN"))
    private void tfc$tint(ItemParticleOption option, ClientLevel level, double x, double y, double z,
        double dx, double dy, double dz, RandomSource random, CallbackInfoReturnable<Particle> cir)
    {
        if (!(cir.getReturnValue() instanceof SingleQuadParticle particle)) return;
        var state = (ParticleItemRenderStateAccess) (Object) ((ParticleItemProviderAccess) this).tfc$scratchRenderState();
        if (state.tfc$activeLayerCount() == 0) return;
        var tints = state.tfc$layers()[0].tintLayers();
        if (tints.isEmpty()) return;
        int color = tints.getInt(0);
        particle.setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f);
    }
}

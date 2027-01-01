/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin.client;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemStackRenderState.class)
interface ParticleItemRenderStateAccess
{
    @Accessor("activeLayerCount") int tfc$activeLayerCount();
    @Accessor("layers") ItemStackRenderState.LayerRenderState[] tfc$layers();
}

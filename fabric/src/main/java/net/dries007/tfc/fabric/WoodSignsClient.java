/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.StandingSignRenderer;
import net.minecraft.client.renderer.blockentity.HangingSignRenderer;
import net.minecraft.client.renderer.blockentity.state.StandingSignRenderState;
import net.minecraft.client.renderer.blockentity.state.HangingSignRenderState;
import net.minecraft.core.Registry;
import net.minecraft.world.level.block.entity.SignBlockEntity;

final class WoodSignsClient
{
    static void register()
    {
        final BlockEntityRendererProvider<SignBlockEntity, StandingSignRenderState> normal = StandingSignRenderer::new;
        final BlockEntityRendererProvider<SignBlockEntity, HangingSignRenderState> hanging = HangingSignRenderer::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("sign"), normal);
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("hanging_sign"), hanging);
    }
}

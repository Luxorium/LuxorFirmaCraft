/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.FallingBlockRenderer;
import net.minecraft.core.Registry;
import net.minecraft.world.entity.item.FallingBlockEntity;

final class StoneFallingClient
{
    static void register()
    {
        final EntityRendererProvider<FallingBlockEntity> provider = FallingBlockRenderer::new;
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, LFC.id("falling_block"), provider);
    }
}

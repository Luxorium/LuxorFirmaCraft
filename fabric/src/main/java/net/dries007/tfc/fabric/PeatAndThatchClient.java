/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.minecraft.client.color.block.BlockTintSources;
final class PeatAndThatchClient
{
    static void register() { BlockColorRegistry.register(List.of(BlockTintSources.constant(-1), BlockTintSources.grass()),LFC.block("peat_grass")); }
    private PeatAndThatchClient() {}
}

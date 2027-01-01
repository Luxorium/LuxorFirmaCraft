/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.List;
import net.fabricmc.fabric.api.registry.LandPathTypeRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.pathfinder.PathType;

/** Animals and monsters walk around hot blocks. */
final class HotPaths
{
    private static final List<String> FIRES = List.of("firepit", "grill", "pot", "stove", "stove_pot", "charcoal_forge", "molten", "hydrothermal_vent");
    private static final List<String> NEAR_FIRE = List.of("glass_basin", "hot_poured_glass");

    static void register()
    {
        for (Block block : BuiltInRegistries.BLOCK)
        {
            final var id = BuiltInRegistries.BLOCK.getKey(block);
            if (!id.getNamespace().equals(LFC.MOD_ID)) continue;
            if (FIRES.contains(id.getPath())) LandPathTypeRegistry.register(block, PathType.FIRE, PathType.FIRE_IN_NEIGHBOR);
            else if (id.getPath().startsWith("rock/magma/")) LandPathTypeRegistry.register(block, PathType.LAVA, PathType.FIRE_IN_NEIGHBOR);
            else if (NEAR_FIRE.contains(id.getPath())) LandPathTypeRegistry.register(block, PathType.FIRE_IN_NEIGHBOR, null);
        }
    }

    private HotPaths() {}
}

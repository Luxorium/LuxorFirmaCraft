/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/** Server-side hooks for the original block-action advancement criteria. */
public final class StoneAdvancements
{
    private StoneAdvancements() {}

    /** Call after successfully creating a firepit, grill, or cooking pot. */
    public static void firepitCreated(ServerPlayer player, BlockState state) { StoneChiseledTrigger.firepitCreated(player, state); }

    /** Call after successfully converting a rock block into an anvil. */
    public static void rockAnvil(ServerPlayer player, BlockState state) { StoneChiseledTrigger.rockAnvil(player, state); }

    /** Call when the named, original TFC event has actually happened. */
    public static void generic(ServerPlayer player, String name) { StoneGenericTrigger.fire(player, name); }

    /** Call when a player successfully lights a TFC block. */
    public static void lit(ServerPlayer player, BlockState state) { StoneChiseledTrigger.lit(player, state); }
}

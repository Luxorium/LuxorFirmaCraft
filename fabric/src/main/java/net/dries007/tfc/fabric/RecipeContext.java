/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.function.Supplier;
import java.util.function.Consumer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Scoped crafting context. Always restored, including when recipe code fails. */
public final class RecipeContext
{
    private record State(ServerLevel level, ServerPlayer player, boolean remainder, Consumer<ItemStack> products) {}
    private static final ThreadLocal<State> CURRENT = new ThreadLocal<>();

    public static <T> T with(Level level, Player player, boolean remainder, Supplier<T> action)
    {
        return with(level, player, remainder, null, action);
    }

    public static <T> T with(Level level, Player player, boolean remainder, Consumer<ItemStack> products, Supplier<T> action)
    {
        State previous = CURRENT.get();
        CURRENT.set(new State(level instanceof ServerLevel server ? server : null,
            player instanceof ServerPlayer serverPlayer ? serverPlayer : null, remainder, products));
        try { return action.get(); }
        finally { if (previous == null) CURRENT.remove(); else CURRENT.set(previous); }
    }
    static ServerLevel level() { State state = CURRENT.get(); return state == null ? null : state.level; }
    static ServerPlayer player() { State state = CURRENT.get(); return state == null ? null : state.player; }
    static boolean remainder() { State state = CURRENT.get(); return state != null && state.remainder; }
    static void extraProduct(ItemStack extra)
    {
        State state = CURRENT.get();
        if (state == null || !state.remainder) return;
        if (state.products != null) state.products.accept(extra);
        else if (state.player != null)
        {
            state.player.getInventory().add(extra);
            if (!extra.isEmpty()) state.player.drop(extra, false, net.minecraft.util.Prediction.SERVER_ONLY);
        }
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Objects;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Register listeners during common initialization. All hooks run on the server except the dual-side prospecting notification. */
public final class TFCEvents
{
    /** PASS continues dispatch. HANDLED claims a successful interaction. DENY prevents the action. */
    public enum Action { PASS, HANDLED, DENY }
    public enum Prospect { NOTHING, FOUND, TRACES, SMALL, MEDIUM, LARGE, VERY_LARGE }

    /** Player can be null for automatic ignition. Treat the initiating stack as read-only. */
    @FunctionalInterface
    public interface StartFire
    {
        Action start(ServerLevel level, BlockPos pos, BlockState state, Direction face, Player player, ItemStack stack, boolean strong);
    }

    /** Called once per affected block. A splash supplies the whole volume and may have no player. */
    @FunctionalInterface
    public interface DouseFire
    {
        Action douse(ServerLevel level, BlockPos pos, BlockState state, AABB bounds, Player player);
    }

    /** Returning false leaves the original break in place and prevents felling the rest of the tree. */
    @FunctionalInterface
    public interface Logging
    {
        boolean allow(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player, ItemStack axe);
    }

    /** Fired once on the server and once on the sampling client. NOTHING reports the clicked block. */
    @FunctionalInterface
    public interface Prospected
    {
        void after(Player player, Prospect result, Block block);
    }

    /**
     * Edit the pending product in place. False stops dispatch and prevents animal wear.
     * As in TFC, cancellation also blocks milk and feathers. For wool and eggs explicitly
     * supply an empty item to suppress the drop. The animal still takes its cooldown.
     */
    @FunctionalInterface
    public interface Product
    {
        boolean allow(AnimalProduct product);
    }

    /** Called once per server player instance. Return the current calculator, wrap it, or replace it. */
    @FunctionalInterface
    public interface NutritionData
    {
        NutritionProvider select(ServerPlayer player, NutritionProvider current);
    }

    public static final Event<StartFire> START_FIRE = EventFactory.createArrayBacked(StartFire.class, listeners ->
        (level, pos, state, face, player, stack, strong) -> {
            for (StartFire listener : listeners)
            {
                final Action result = Objects.requireNonNull(listener.start(level, pos, state, face, player, stack, strong));
                if (result != Action.PASS) return result;
            }
            return Action.PASS;
        });

    public static final Event<DouseFire> DOUSE_FIRE = EventFactory.createArrayBacked(DouseFire.class, listeners ->
        (level, pos, state, bounds, player) -> {
            for (DouseFire listener : listeners)
            {
                final Action result = Objects.requireNonNull(listener.douse(level, pos, state, bounds, player));
                if (result != Action.PASS) return result;
            }
            return Action.PASS;
        });

    public static final Event<Logging> LOGGING = EventFactory.createArrayBacked(Logging.class, listeners ->
        (level, pos, state, player, axe) -> {
            for (Logging listener : listeners) if (!listener.allow(level, pos, state, player, axe)) return false;
            return true;
        });

    public static final Event<Prospected> PROSPECTED = EventFactory.createArrayBacked(Prospected.class, listeners ->
        (player, result, block) -> {
            for (Prospected listener : listeners) listener.after(player, result, block);
        });

    public static final Event<Product> ANIMAL_PRODUCT = EventFactory.createArrayBacked(Product.class, listeners ->
        product -> {
            for (Product listener : listeners) if (!listener.allow(product)) return false;
            return true;
        });

    public static final Event<NutritionData> NUTRITION_DATA = EventFactory.createArrayBacked(NutritionData.class, listeners ->
        (player, current) -> {
            for (NutritionData listener : listeners) current = Objects.requireNonNull(listener.select(player, current));
            return current;
        });

    private TFCEvents() {}
}

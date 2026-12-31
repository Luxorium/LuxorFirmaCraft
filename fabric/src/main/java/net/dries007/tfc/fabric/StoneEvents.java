/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.List;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Informational server callback for queued and warning-only collapses. */
public final class StoneEvents
{
    private StoneEvents() {}
    public static final Event<Collapse> COLLAPSE = EventFactory.createArrayBacked(Collapse.class, listeners ->
        (level, center, positions, radiusSquared, fake) -> {
            for (Collapse listener : listeners) listener.onCollapse(level, center, positions, radiusSquared, fake);
        });

    @FunctionalInterface
    public interface Collapse
    {
        void onCollapse(ServerLevel level, BlockPos center, List<BlockPos> positions, double radiusSquared, boolean fake);
    }
}

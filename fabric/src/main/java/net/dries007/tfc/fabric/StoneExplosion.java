/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

public final class StoneExplosion
{
    private StoneExplosion() {}

    /** Called before the explosion destroys its calculated block list. */
    public static void queue(ServerLevel level, BlockPos center, Collection<BlockPos> positions)
    {
        StoneConfig options = StoneConfig.get();
        if (!options.collapsing() || !options.explosionCollapsing()) return;
        final Set<BlockPos> next = new HashSet<>();
        double radiusSquared = 0;
        for (BlockPos pos : positions)
        {
            radiusSquared = Math.max(radiusSquared, pos.distSqr(center));
            if (level.getRandom().nextFloat() < options.explosionChance()) next.add(pos.above().immutable());
        }
        if (!next.isEmpty())
        {
            StoneCollapseData.get(level).add(new StoneCollapseData.Collapse(center.immutable(), next, radiusSquared));
            StoneEvents.COLLAPSE.invoker().onCollapse(level, center.immutable(), java.util.List.copyOf(next), radiusSquared, false);
        }
    }
}

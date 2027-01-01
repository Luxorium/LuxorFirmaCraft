/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import java.util.stream.Stream;
import net.minecraft.core.Holder;

public interface FeatureConfiguration
{
    /** Features that this one may place. */
    default Stream<Holder<net.minecraft.world.level.levelgen.feature.Feature>> features() { return Stream.empty(); }
}

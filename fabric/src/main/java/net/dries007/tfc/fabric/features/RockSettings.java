/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import java.util.Optional;
import net.minecraft.world.level.block.Block;

public record RockSettings(Block raw, Block hardened, Block gravel, Block cobble, Optional<Block> spike, Optional<Block> loose, Optional<Block> mossyLoose) {}

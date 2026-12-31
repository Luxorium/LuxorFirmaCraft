/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.state.BlockState;

final class WoodWorkbench extends CraftingTableBlock
{
    WoodWorkbench(Properties properties) { super(properties); }
    @Override protected MenuProvider getMenuProvider(BlockState state,Level level,BlockPos pos)
    {
        return WorkbenchMenu.provider(level, pos);
    }
}

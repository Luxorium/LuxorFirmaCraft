/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/** Vanilla crafting behavior with TFC's workbench tag and its native menu ID. */
final class WorkbenchMenu extends CraftingMenu
{
    private static final TagKey<Block> WORKBENCHES = TagKey.create(Registries.BLOCK, LFC.id("workbenches"));
    private static final MenuType<WorkbenchMenu> TYPE = new MenuType<>(WorkbenchMenu::new, FeatureFlags.VANILLA_SET);
    private final ContainerLevelAccess access;

    static void register() { Registry.register(BuiltInRegistries.MENU, LFC.id("workbench"), TYPE); }
    static MenuProvider provider(Level level, BlockPos pos)
    {
        final ContainerLevelAccess access = ContainerLevelAccess.create(level, pos);
        return new SimpleMenuProvider((id, inventory, player) -> new WorkbenchMenu(id, inventory, access), Component.translatable("container.crafting"));
    }
    WorkbenchMenu(int id, Inventory inventory) { this(id, inventory, ContainerLevelAccess.NULL); }
    private WorkbenchMenu(int id, Inventory inventory, ContainerLevelAccess access) { super(id, inventory, access); this.access = access; }
    @Override public MenuType<?> getType() { return TYPE; }
    @Override public boolean stillValid(Player player)
    {
        return access.evaluate((level, pos) -> level.getBlockState(pos).is(WORKBENCHES)
            && player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) <= 64, true);
    }
}

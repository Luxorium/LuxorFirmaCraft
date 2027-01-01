/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;

final class AnvilMenu extends AbstractContainerMenu
{
    private static final ExtendedMenuType<AnvilMenu, BlockPos> TYPE = new ExtendedMenuType<>(AnvilMenu::new, BlockPos.STREAM_CODEC);
    static final int PREVIEW = 4, PLAYER_START = 5;
    private final AnvilData anvil;
    private final BlockPos pos;
    private final SimpleContainer preview = new SimpleContainer(1);
    final SimpleContainerData data = new SimpleContainerData(10);

    static void register() { Registry.register(BuiltInRegistries.MENU, LFC.id("anvil"), TYPE); }
    static void open(ServerPlayer player, AnvilData anvil)
    {
        player.openMenu(new ExtendedMenuProvider<BlockPos>() {
            @Override public BlockPos getScreenOpeningData(ServerPlayer viewer) { return anvil.getBlockPos(); }
            @Override public Component getDisplayName() { return Component.translatable("tfc.block_entity.anvil"); }
            @Override public AnvilMenu createMenu(int id, Inventory inventory, Player viewer) { return new AnvilMenu(id, inventory, anvil.getBlockPos(), anvil); }
        });
    }
    private AnvilMenu(int id, Inventory inventory, BlockPos pos) { this(id, inventory, pos, null); }
    private AnvilMenu(int id, Inventory player, BlockPos pos, AnvilData anvil)
    {
        super(TYPE, id);
        this.pos = pos;
        this.anvil = anvil;
        SimpleContainer slots = anvil == null ? new SimpleContainer(4) : anvil.inventory;
        // Each 26.4 slot group catches clicks throughout its bounds. Keep the space for the forge buttons clear.
        addSlot(new Slot(slots, AnvilData.MAIN, 22, 76, Slot.Section.INPUT) {
            @Override public boolean mayPlace(ItemStack stack) { return anvil == null || !anvil.reserved(AnvilData.MAIN); }
            @Override public int getMaxStackSize() { return 1; }
            @Override public void onTake(Player player, ItemStack stack) { AnvilWorking.clearIfUnworked(stack); super.onTake(player, stack); }
        });
        addSlot(new Slot(slots, AnvilData.SECOND, 22, 20, Slot.Section.SECOND_INPUT) {
            @Override public boolean mayPlace(ItemStack stack) { return anvil == null || !anvil.reserved(AnvilData.SECOND); }
            @Override public int getMaxStackSize() { return 1; }
        });
        addSlot(new Slot(slots, AnvilData.HAMMER, 138, 76, Slot.Section.EQUIPMENT) {
            @Override public boolean mayPlace(ItemStack stack) { return stack.is(AnvilBlock.HAMMER) && (anvil == null || !anvil.reserved(AnvilData.HAMMER)); }
            @Override public int getMaxStackSize() { return 1; }
        });
        addSlot(new Slot(slots, AnvilData.FLUX, 22, 38, Slot.Section.SECOND_INPUT) {
            @Override public boolean mayPlace(ItemStack stack) { return stack.is(AnvilBlock.FLUX) && (anvil == null || !anvil.reserved(AnvilData.FLUX)); }
        });
        addSlot(new Slot(preview, 0, 138, 20, Slot.Section.RESULT) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
            @Override public boolean mayPickup(Player player) { return false; }
        });
        addDataSlots(data);
        addStandardInventorySlots(player, 8, 125);
    }

    @Override public void broadcastChanges()
    {
        if (anvil != null)
        {
            anvil.selectDefault();
            List<RecipeHolder<AnvilRecipe>> options = anvil.options();
            RecipeHolder<AnvilRecipe> selected = anvil.current();
            AnvilWorking work = AnvilWorking.get(anvil.inventory.getItem(AnvilData.MAIN));
            data.set(0, work.work());
            data.set(1, selected == null ? -1 : work.target());
            data.set(2, selected == null ? 0 : options.indexOf(selected) + 1);
            data.set(3, options.size());
            for (int i = 0; i < 3; i++)
            {
                data.set(4 + i, i < work.steps().steps().size() ? work.steps().steps().get(i).ordinal() + 1 : 0);
                data.set(7 + i, selected != null && i < selected.value().rules().size() ? selected.value().rules().get(i).ordinal() + 1 : 0);
            }
            ItemStack result = selected == null ? ItemStack.EMPTY : selected.value().result().create();
            if (!ItemStack.matches(preview.getItem(0), result)) preview.setItem(0, result);
        }
        super.broadcastChanges();
    }

    /** Selects a plan by recipe id. Only plans that fit the current input and anvil tier are accepted. */
    void choose(ServerPlayer player, net.minecraft.resources.Identifier recipe)
    {
        if (anvil == null || !stillValid(player)) return;
        for (RecipeHolder<AnvilRecipe> option : anvil.options())
            if (option.id().identifier().equals(recipe)) { anvil.choose(option); return; }
    }

    int tier(net.minecraft.world.level.Level level)
    { return level.getBlockState(pos).getBlock() instanceof AnvilBlock block ? block.tier : 0; }

    @Override public boolean clickMenuButton(Player player, int id)
    {
        if (!(player instanceof ServerPlayer server) || !player.canInteractWithLevel() || anvil == null || !stillValid(player)) return false;
        if (id >= 0 && id < AnvilStep.VALUES.length) { anvil.work(server, AnvilStep.VALUES[id]); return true; }
        if (id == 10)
        {
            if (anvil.inventory.getItem(AnvilData.HAMMER).is(AnvilBlock.HAMMER) || player.getMainHandItem().is(AnvilBlock.HAMMER)) anvil.weld(server, false);
            return true;
        }
        if (id == 8 || id == 9)
        {
            List<RecipeHolder<AnvilRecipe>> choices = anvil.options();
            if (choices.isEmpty()) return false;
            int current = choices.indexOf(anvil.current());
            int next = current < 0 ? 0 : Math.floorMod(current + (id == 8 ? -1 : 1), choices.size());
            anvil.choose(choices.get(next));
            return true;
        }
        return false;
    }

    @Override public boolean stillValid(Player player)
    {
        return anvil == null || InputValidation.blockEntity(player, anvil);
    }
    @Override public ItemStack quickMoveStack(Player player, int index)
    {
        if (!stillValid(player) || index < 0 || index >= slots.size() || index == PREVIEW) return ItemStack.EMPTY;
        Slot slot = getSlot(index);
        ItemStack stack = slot.getItem();
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack copy = stack.copy();
        if (index < PREVIEW)
        {
            AnvilWorking prior = index == AnvilData.MAIN ? stack.get(AnvilWorking.TYPE) : null;
            if (index == AnvilData.MAIN) AnvilWorking.clearIfUnworked(stack);
            if (!moveItemStackTo(stack, PLAYER_START, slots.size(), false))
            {
                if (prior != null) stack.set(AnvilWorking.TYPE, prior);
                return ItemStack.EMPTY;
            }
        }
        else if (getSlot(AnvilData.HAMMER).mayPlace(stack) && moveItemStackTo(stack, AnvilData.HAMMER, AnvilData.HAMMER + 1, false)) {}
        else if (getSlot(AnvilData.FLUX).mayPlace(stack) && moveItemStackTo(stack, AnvilData.FLUX, AnvilData.FLUX + 1, false)) {}
        else if (!moveItemStackTo(stack, AnvilData.MAIN, AnvilData.SECOND + 1, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return copy;
    }
}

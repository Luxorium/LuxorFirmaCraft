/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.dries007.tfc.fabric.common.component.food.FoodData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Server-calculated output; taking N salads consumes N bowls and one of each occupied input per salad. */
final class SaladMenu extends AbstractContainerMenu
{
    private static final int BOWL = 5, OUTPUT = 6, PLAYER_FIRST = 7, PLAYER_END = 43;
    private static final String[] NUTRIENTS = {"grain", "fruit", "vegetables", "protein", "dairy"};
    private final Player owner;
    private boolean updating;
    final SimpleContainer inventory = new SimpleContainer(7) {
        @Override public void setChanged() { super.setChanged(); if (!updating) slotsChanged(this); }
    };

    SaladMenu(int id, Inventory playerInventory, boolean takeHeldBowl)
    {
        super(Salad.TYPE, id);
        owner = playerInventory.player;
        for (int i = 0; i < 5; i++)
            addSlot(new Slot(inventory, i, 44 + 18 * i, 24, Slot.Section.INPUT) {
                @Override public boolean mayPlace(ItemStack item) { return item.is(Salad.INGREDIENTS); }
            });
        addSlot(new Slot(inventory, BOWL, 44, 56, Slot.Section.INPUT) {
            @Override public boolean mayPlace(ItemStack item) { return item.is(Salad.BOWLS); }
        });
        addSlot(new Slot(inventory, OUTPUT, 116, 56, Slot.Section.RESULT) {
            @Override public boolean mayPlace(ItemStack item) { return false; }
            @Override public boolean mayPickup(Player player)
            {
                if (player.level() instanceof ServerLevel server && !validIngredients(server)) { refresh(); return false; }
                return super.mayPickup(player);
            }
            @Override public void onTake(Player player, ItemStack stack)
            {
                if (player.level() instanceof ServerLevel) consume(stack.getCount());
                super.onTake(player, stack);
            }
        });
        addStandardInventorySlots(playerInventory, 8, 84);
        if (takeHeldBowl && owner.level() instanceof ServerLevel)
        {
            final InteractionHand hand = owner.getMainHandItem().is(Salad.BOWLS) ? InteractionHand.MAIN_HAND
                : owner.getOffhandItem().is(Salad.BOWLS) ? InteractionHand.OFF_HAND : null;
            if (hand != null)
            {
                ItemStack bowls = owner.getItemInHand(hand).copy();
                owner.setItemInHand(hand, ItemStack.EMPTY);
                inventory.setItem(BOWL, bowls);
            }
        }
    }

    @Override public boolean stillValid(Player player) { return player == owner; }
    @Override public void slotsChanged(Container changed) { super.slotsChanged(changed); refresh(); }
    private boolean validIngredients(ServerLevel level)
    {
        if (inventory.getItem(BOWL).isEmpty() || !inventory.getItem(BOWL).is(Salad.BOWLS)) return false;
        boolean hasFood = false;
        for (int i = 0; i < 5; i++)
        {
            ItemStack ingredient = inventory.getItem(i);
            if (ingredient.isEmpty()) continue;
            if (!ingredient.is(Salad.INGREDIENTS) || SurvivalFood.profile(ingredient) == null || Survival.isRotten(level, ingredient)) return false;
            hasFood = true;
        }
        return hasFood;
    }

    private void refresh()
    {
        if (updating || !(owner.level() instanceof ServerLevel server)) return;
        ItemStack result = ItemStack.EMPTY;
        if (validIngredients(server))
        {
            final float[] nutrition = new float[5];
            float water = 0, saturation = 0;
            int count = inventory.getItem(BOWL).getCount();
            List<ItemStack> ingredients = new ArrayList<>();
            for (int slot = 0; slot < 5; slot++)
            {
                ItemStack stack = inventory.getItem(slot);
                if (stack.isEmpty()) continue;
                final SurvivalFood.Profile food = SurvivalFood.profile(stack);
                if (food == null) continue;
                count = Math.min(count, stack.getCount());
                ingredients.add(stack.copyWithCount(1));
                water += food.water() * .75f;
                saturation += food.saturation() * .75f;
                for (int i = 0; i < 5; i++) nutrition[i] += food.nutrients()[i] * .75f;
            }
            int best = -1;
            float maximum = 0;
            for (int i = 0; i < nutrition.length; i++) if (nutrition[i] > maximum) { maximum = nutrition[i]; best = i; }
            if (best >= 0 && count > 0)
            {
                final var item = BuiltInRegistries.ITEM.getOptional(LFC.id("food/" + NUTRIENTS[best] + "_salad")).orElse(null);
                if (item != null)
                {
                    result = new ItemStack(item, Math.min(count, item.getDefaultMaxStackSize()));
                    RecipeMeal.setIngredients(result, ingredients);
                    result.set(RecipeBowl.TYPE, new RecipeBowl(inventory.getItem(BOWL).copyWithCount(1)));
                    result.set(SurvivalFood.TYPE, new SurvivalFood(SurvivalFood.rounded(CalendarSystem.playerTicks(server)), -1,
                        List.of(), Optional.of(new FoodData(4, water, saturation, 0, nutrition, 4.0f))));
                }
            }
        }
        updating = true;
        try { inventory.setItem(OUTPUT, result); }
        finally { updating = false; }
    }

    private void consume(int amount)
    {
        if (amount <= 0) return;
        updating = true;
        try { for (int i = 0; i <= BOWL; i++) inventory.getItem(i).shrink(amount); inventory.setChanged(); }
        finally { updating = false; }
        refresh();
    }

    @Override public ItemStack quickMoveStack(Player player, int index)
    {
        if (index < 0 || index >= PLAYER_END || !stillValid(player)) return ItemStack.EMPTY;
        Slot slot = getSlot(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        final ItemStack stack = slot.getItem(), original = stack.copy();
        final int before = stack.getCount();
        boolean moved;
        updating = true;
        try
        {
            moved = index < PLAYER_FIRST ? moveItemStackTo(stack, PLAYER_FIRST, PLAYER_END, false)
                : moveItemStackTo(stack, 0, BOWL + 1, false);
            if (moved) { if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged(); }
        }
        finally { updating = false; }
        final int taken = before - stack.getCount();
        if (!moved || taken <= 0) { refresh(); return ItemStack.EMPTY; }
        slot.onTake(player, original.copyWithCount(taken));
        refresh();
        return original;
    }

    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) { return slot.index != OUTPUT && super.canTakeItemForPickAll(stack, slot); }
    @Override public void removed(Player player)
    {
        super.removed(player);
        updating = true;
        try { inventory.setItem(OUTPUT, ItemStack.EMPTY); clearContainer(player, inventory); }
        finally { updating = false; }
    }
}

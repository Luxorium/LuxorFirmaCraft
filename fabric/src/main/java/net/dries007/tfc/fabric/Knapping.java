/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.List;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import net.dries007.tfc.fabric.util.data.KnappingType;
import net.dries007.tfc.util.data.KnappingPattern;

public final class Knapping extends AbstractContainerMenu
{
    private static final ExtendedMenuType<Knapping, ItemStack> TYPE = new ExtendedMenuType<>(Knapping::new, ItemStack.STREAM_CODEC);
    static void register()
    {
        sound("stone");
        sound("clay");
        sound("leather");
        KnappingTools.register();
        KnappingRecipe.register();
        Registry.register(BuiltInRegistries.MENU, LFC.id("knapping"), TYPE);
        LFC.item("goat_horn", Item::new);
        LFC.item("fire_clay", Item::new);
        for (String name : List.of(
            "axe_head_mold", "bell_mold", "blowpipe", "bowl", "brick", "channel", "chisel_head_mold",
            "crucible", "fire_brick", "fire_ingot_mold", "flower_pot", "hammer_head_mold", "hoe_head_mold",
            "ingot_mold", "javelin_head_mold", "jug", "knife_blade_mold", "large_vessel", "mace_head_mold",
            "mold_table", "pan", "pickaxe_head_mold", "pot", "propick_head_mold", "saw_blade_mold",
            "scythe_blade_mold", "shovel_head_mold", "spindle_head", "sword_blade_mold", "vessel"))
        {
            LFC.item("ceramic/unfired_" + name, Item::new);
        }

        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) return InteractionResult.PASS;
            final ItemStack stack = player.getMainHandItem();
            if (KnappingType.get(stack) == null) return InteractionResult.PASS;
            if (player instanceof ServerPlayer server) server.openMenu(new Provider(stack.copy()));
            return InteractionResult.SUCCESS;
        });
    }

    private static Holder<SoundEvent> sound(String name)
    {
        final Identifier id = LFC.id("item.knapping." + name);
        return Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    private record Provider(ItemStack stack) implements ExtendedMenuProvider<ItemStack>
    {
        @Override
        public ItemStack getScreenOpeningData(ServerPlayer player)
        {
            return stack;
        }

        @Override
        public Component getDisplayName()
        {
            return Component.translatable("tfc.screen.knapping");
        }

        @Override
        public Knapping createMenu(int id, Inventory inventory, Player player)
        {
            return new Knapping(id, inventory, stack);
        }
    }

    final KnappingPattern pattern = new KnappingPattern();
    final ItemStack source;
    final KnappingType material;
    final Identifier materialId;
    private final int selected;
    private final SimpleContainer result = new SimpleContainer(1);
    private boolean paid;
    private boolean finished;

    Knapping(int id, Inventory inventory, ItemStack stack)
    {
        super(TYPE, id);
        source = stack;
        material = java.util.Objects.requireNonNull(KnappingType.get(stack));
        materialId = KnappingType.MANAGER.getIdOrThrow(material);
        selected = inventory.getSelectedSlot();

        addSlot(new Slot(result, 0, 128, 46, Slot.Section.RESULT)
        {
            @Override
            public boolean mayPlace(ItemStack item)
            {
                return false;
            }

            @Override
            public void onTake(Player player, ItemStack item)
            {
                finish(player);
                super.onTake(player, item);
            }
        });
        addStandardInventorySlots(inventory, 8, 104);
        for (int y = 0; y < 5; y++) addDataSlot(row(y));
    }

    private DataSlot row(int y)
    {
        return new DataSlot()
        {
            @Override
            public int get()
            {
                int bits = 0;
                for (int x = 0; x < 5; x++) if (pattern.get(x, y)) bits |= 1 << x;
                return bits;
            }

            @Override
            public void set(int bits)
            {
                for (int x = 0; x < 5; x++) pattern.set(x, y, (bits & (1 << x)) != 0);
            }
        };
    }

    @Override
    public boolean stillValid(Player player)
    {
        final ItemStack held = player.getMainHandItem();
        return !player.isSpectator() && (paid || (selected == player.getInventory().getSelectedSlot()
            && ItemStack.isSameItemSameComponents(held, source) && material.matches(held)));
    }

    @Override
    public boolean clickMenuButton(Player player, int index)
    {
        if (!(player.level() instanceof ServerLevel level) || finished || index < 0 || index >= 25
            || !pattern.get(index) || !stillValid(player)) return false;

        if (!material.consumeAfterComplete()) pay(player);
        pattern.set(index, false);
        final KnappingRecipe.Input input = new KnappingRecipe.Input(materialId, pattern, source);
        result.setItem(0, level.recipeAccess().getRecipeFor(KnappingRecipe.TYPE, input, level)
            .map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY));
        broadcastChanges();
        return true;
    }

    private void pay(Player player)
    {
        if (!paid && player instanceof ServerPlayer)
        {
            player.getMainHandItem().consume(material.amountToConsume(), player);
            paid = true;
        }
    }

    private void finish(Player player)
    {
        pay(player);
        finished = true;
        pattern.setAll(false);
    }

    @Override
    public void clicked(int slot, int button, ContainerInput input, Player player)
    {
        if (slot == 28 + selected || input == ContainerInput.PICKUP_ALL || input == ContainerInput.SWAP) return;
        if (player instanceof ServerPlayer && !stillValid(player)) return;
        super.clicked(slot, button, input, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index)
    {
        if (index != 0 || !stillValid(player)) return ItemStack.EMPTY;
        final Slot slot = getSlot(0);
        final ItemStack stack = slot.getItem();
        final ItemStack copy = stack.copy();
        if (stack.isEmpty() || !moveItemStackTo(stack, 1, slots.size(), true)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return copy;
    }

    @Override
    public void removed(Player player)
    {
        super.removed(player);
        if (player instanceof ServerPlayer && !result.isEmpty() && stillValid(player))
        {
            finish(player);
            clearContainer(player, result);
        }
    }
}

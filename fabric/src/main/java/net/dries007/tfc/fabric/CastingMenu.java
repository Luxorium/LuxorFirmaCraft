/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

final class CastingMenu extends AbstractContainerMenu
{
    private static final ExtendedMenuType<CastingMenu, ItemStack> INVENTORY = new ExtendedMenuType<>(CastingMenu::new, ItemStack.STREAM_CODEC);
    private static final ExtendedMenuType<CastingMenu, ItemStack> ALLOY = new ExtendedMenuType<>(CastingMenu::new, ItemStack.STREAM_CODEC);

    static void register()
    {
        Registry.register(BuiltInRegistries.MENU, LFC.id("small_vessel_inventory"), INVENTORY);
        Registry.register(BuiltInRegistries.MENU, LFC.id("mold_like_alloy"), ALLOY);
    }

    static void open(ServerPlayer player, ItemStack stack)
    {
        player.openMenu(new ExtendedMenuProvider<ItemStack>()
        {
            @Override
            public ItemStack getScreenOpeningData(ServerPlayer viewer)
            {
                return stack.copy();
            }

            @Override
            public Component getDisplayName()
            {
                return stack.getHoverName();
            }

            @Override
            public CastingMenu createMenu(int id, Inventory inventory, Player viewer)
            {
                return new CastingMenu(id, inventory, stack);
            }
        });
    }

    final boolean pouring;
    final SimpleContainer contents;
    private final Player owner;
    private final ItemStack source;
    private final int selected;
    private final int locked;
    private long lastPour = Long.MIN_VALUE;
    private record FoodAnchor(SurvivalFood displayed, SurvivalFood preserved) {}
    private final java.util.IdentityHashMap<ItemStack, FoodAnchor> preservedFood = new java.util.IdentityHashMap<>();

    private CastingMenu(int id, Inventory inventory, ItemStack stack)
    {
        super(stack.has(Casting.METAL) ? ALLOY : INVENTORY, id);
        owner = inventory.player;
        source = stack;
        selected = inventory.getSelectedSlot();
        pouring = stack.has(Casting.METAL);
        final int size = pouring ? 1 : Casting.SLOTS;
        locked = size + 27 + selected;
        contents = new SimpleContainer(size)
        {
            @Override
            public void setChanged()
            {
                super.setChanged();
                if (!pouring && owner instanceof ServerPlayer && CastingMenu.this.stillValid(owner))
                {
                    writeContents();
                }
            }
        };
        if (!pouring)
        {
            VesselItem.read(stack, owner, contents.getItems());
            if(owner instanceof ServerPlayer) anchorLoadedFood();
        }
        for (int i = 0; i < size; i++)
        {
            final int x = pouring ? 80 : 71 + i % 2 * 18;
            final int y = pouring ? 34 : 23 + i / 2 * 18;
            addSlot(new Slot(contents, i, x, y, Slot.Section.INPUT)
            {
                @Override
                public boolean mayPlace(ItemStack input)
                {
                    if (!pouring) return VesselItem.canContainItem(input, TFCConfig.server(owner.level()).smallVesselMaximumItemSize.get());
                    if (input.isEmpty()) return false;
                    final var context = net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext.withConstant(input.copyWithCount(1));
                    return context.find(net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.ITEM) != null;
                }

                @Override
                public int getMaxStackSize()
                {
                    return pouring ? 1 : Casting.SLOT_LIMIT;
                }
            });
        }
        addStandardInventorySlots(inventory, 8, 84);
    }

    /** Keep a preserved snapshot for each live menu stack while exposing an unpreserved extraction view. */
    private void anchorLoadedFood()
    {
        final var saved=net.minecraft.core.NonNullList.withSize(Casting.SLOTS,ItemStack.EMPTY);
        source.getOrDefault(net.minecraft.core.component.DataComponents.CONTAINER,
            net.minecraft.world.item.component.ItemContainerContents.EMPTY).copyInto(saved);
        for(int i=0;i<saved.size();i++)
        {
            ItemStack live=contents.getItem(i); SurvivalFood shown=live.get(SurvivalFood.TYPE), stored=saved.get(i).get(SurvivalFood.TYPE);
            if(shown!=null && stored!=null && (stored.sealedAt()>=0 || stored.traits().contains(LFC.id("preserved"))))
                preservedFood.put(live,new FoodAnchor(shown,stored));
        }
    }

    private void writeContents()
    {
        final var stored=net.minecraft.core.NonNullList.withSize(Casting.SLOTS,ItemStack.EMPTY);
        final var next=new java.util.IdentityHashMap<ItemStack,FoodAnchor>();
        final var level=(net.minecraft.server.level.ServerLevel)owner.level();
        for(int i=0;i<stored.size();i++)
        {
            ItemStack live=contents.getItem(i); if(live.isEmpty())continue;
            ItemStack copy=live.copy(); FoodAnchor anchor=preservedFood.get(live);
            SurvivalFood shown=live.get(SurvivalFood.TYPE);
            if(anchor!=null && java.util.Objects.equals(shown,anchor.displayed())) copy.set(SurvivalFood.TYPE,anchor.preserved());
            else Survival.setPreserved(level,copy,true);
            SurvivalFood saved=copy.get(SurvivalFood.TYPE);
            if(shown==null && saved!=null)
            {
                ItemStack preview=copy.copy(); Survival.setPreserved(level,preview,false);
                shown=preview.get(SurvivalFood.TYPE);
                if(shown!=null) live.set(SurvivalFood.TYPE,shown);
            }
            if(shown!=null && saved!=null && (saved.sealedAt()>=0 || saved.traits().contains(LFC.id("preserved"))))
                next.put(live,new FoodAnchor(shown,saved));
            stored.set(i,copy);
        }
        if(stored.stream().allMatch(ItemStack::isEmpty)) source.remove(net.minecraft.core.component.DataComponents.CONTAINER);
        else source.set(net.minecraft.core.component.DataComponents.CONTAINER,net.minecraft.world.item.component.ItemContainerContents.fromItems(stored));
        preservedFood.clear(); preservedFood.putAll(next);
    }

    private void refreshFoodViews()
    {
        if(pouring || !(owner.level() instanceof net.minecraft.server.level.ServerLevel level))return;
        for(int i=0;i<contents.getContainerSize();i++)
        {
            ItemStack live=contents.getItem(i); FoodAnchor anchor=preservedFood.get(live);
            if(anchor==null || !java.util.Objects.equals(live.get(SurvivalFood.TYPE),anchor.displayed()))continue;
            ItemStack preview=live.copy(); preview.set(SurvivalFood.TYPE,anchor.preserved());
            Survival.setPreserved(level,preview,false); SurvivalFood shown=preview.get(SurvivalFood.TYPE);
            if(shown!=null && !shown.equals(anchor.displayed()))
            { live.set(SurvivalFood.TYPE,shown);preservedFood.put(live,new FoodAnchor(shown,anchor.preserved())); }
        }
    }

    ItemStack held()
    {
        return getSlot(locked).getItem();
    }

    @Override
    public boolean stillValid(Player player)
    {
        if (player instanceof ServerPlayer && pouring)
        {
            final Casting.Charge metal = source.get(Casting.METAL);
            if (metal != null && !metal.molten(player.level(), player.level().getGameTime(), Casting.isVessel(source))) return false;
        }
        return player == owner && !player.isSpectator() && player.isAlive() && (!Casting.isVessel(source) || VesselItem.validContents(source))
            && selected == player.getInventory().getSelectedSlot()
            && (!(player instanceof ServerPlayer) || player.getMainHandItem() == source && source.getCount() == 1);
    }

    @Override
    public void broadcastChanges()
    {
        if (!pouring && owner instanceof ServerPlayer && owner.level().getGameTime() % 20 == 0) refreshFoodViews();
        if (pouring && owner instanceof ServerPlayer && owner.getMainHandItem() == source)
            Casting.coolForPour(owner.level(), source, owner.level().getGameTime());
        if (pouring && owner instanceof ServerPlayer && stillValid(owner) && !contents.isEmpty())
        {
            // Menu clicks can call broadcastChanges several times during one tick.
            final long now = owner.level().getGameTime();
            if (now != lastPour)
            {
                lastPour = now;
                final ItemStack target = contents.getItem(0);
                if (target.getItem() instanceof MoldItem || target.getItem() instanceof VesselItem)
                    Casting.pour(owner.level(), source, target, now);
                else if (owner.level() instanceof net.minecraft.server.level.ServerLevel server)
                    pourIntoStorage(server, target, now);
            }
        }
        super.broadcastChanges();
    }

    /** Transfer only after a real item-storage transaction accepts the complete 1 mB. */
    private void pourIntoStorage(net.minecraft.server.level.ServerLevel level, ItemStack target, long now)
    {
        final Casting.Charge from = source.get(Casting.METAL);
        if (from == null || !from.molten(level, now, Casting.isVessel(source))) return;
        final String metal = from.metal(level);
        final var id = MetalAlloy.fluidId(metal);
        final var fluid = id == null ? null : net.minecraft.core.registries.BuiltInRegistries.FLUID.getOptional(id).orElse(null);
        if (fluid == null) return;
        final var context = net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext.ofSingleSlot(
            net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(contents, null).getSlot(0));
        final var storage = context.find(net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.ITEM);
        if (storage == null) return;
        final ItemStack before = target.copy();
        final long unit = net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.BUCKET / 1000;
        try (var transaction = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter())
        {
            if (storage.insert(net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(fluid), unit, transaction) != unit) return;
            transaction.commit();
        }
        final float sourceHeat = from.temperature(level, now, Casting.isVessel(source));
        final HeatComponent oldHeat = before.get(HeatComponent.TYPE);
        final Metals.Heat definition = Metals.heat(before);
        final float capacity = oldHeat != null ? oldHeat.capacity(before) : definition == null ? 0f : definition.capacity();
        if (capacity > 0f && Float.isFinite(capacity))
        {
            final float oldTemp = oldHeat == null ? 0f : oldHeat.temperature(before, CalendarSystem.playerTicks(level));
            final float addedCapacity = Metals.specificHeat(metal);
            final ItemStack updated = contents.getItem(0);
            HeatComponent.setTemperature(updated, level, (oldTemp * capacity + sourceHeat * addedCapacity) / (capacity + addedCapacity));
            contents.setChanged();
        }
        final MetalAlloy remaining = from.alloy();
        remaining.drain(1);
        if (remaining.amount() == 0) { source.remove(Casting.METAL); Casting.storePotteryHeat(source, level, sourceHeat); }
        else source.set(Casting.METAL, Casting.Charge.at(level, remaining, sourceHeat, now, Casting.solidCapacity(source)));
    }

    @Override
    public void clicked(int slot, int button, ContainerInput input, Player player)
    {
        if (!stillValid(player) || slot == locked || input == ContainerInput.SWAP || input == ContainerInput.PICKUP_ALL) return;
        refreshFoodViews();
        super.clicked(slot, button, input, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index)
    {
        if (!stillValid(player) || index < 0 || index >= slots.size() || index == locked) return ItemStack.EMPTY;
        refreshFoodViews();
        final Slot slot = getSlot(index);
        final ItemStack stack = slot.getItem();
        final ItemStack copy = stack.copy();
        final int size = contents.getContainerSize();
        if (stack.isEmpty()) return ItemStack.EMPTY;
        if (index < size)
        {
            if (!moveItemStackTo(stack, size, slots.size(), false)) return ItemStack.EMPTY;
        }
        else if (!getSlot(0).mayPlace(stack) || !moveItemStackTo(stack, 0, size, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return copy;
    }

    @Override
    public void removed(Player player)
    {
        super.removed(player);
        if (pouring && player instanceof ServerPlayer) clearContainer(player, contents);
    }
}

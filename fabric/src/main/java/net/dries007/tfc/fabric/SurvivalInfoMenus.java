/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Server-owned inventory information menus and validated tab transitions. */
final class SurvivalInfoMenus
{
    enum Page
    {
        INVENTORY("container.inventory"), CALENDAR("tfc.screen.calendar"), NUTRITION("tfc.screen.nutrition"),
        CLIMATE("tfc.screen.climate"), BOOK("tfc.tab.field_guide");
        final String title;
        Page(String title) { this.title = title; }
    }
    static final MenuType<SurvivalInfoMenu> CALENDAR = type(Page.CALENDAR);
    static final MenuType<SurvivalInfoMenu> NUTRITION = type(Page.NUTRITION);
    static final MenuType<SurvivalInfoMenu> CLIMATE = type(Page.CLIMATE);

    private static MenuType<SurvivalInfoMenu> type(Page page)
    { return new MenuType<>((id, inventory) -> new SurvivalInfoMenu(id, inventory, page), FeatureFlags.VANILLA_SET); }
    static MenuType<SurvivalInfoMenu> typeOf(Page page)
    {
        return switch (page) { case CALENDAR -> CALENDAR; case NUTRITION -> NUTRITION; case CLIMATE -> CLIMATE;
            default -> throw new IllegalArgumentException("Not an information menu: " + page); };
    }

    static void register()
    {
        Registry.register(BuiltInRegistries.MENU, LFC.id("calendar"), CALENDAR);
        Registry.register(BuiltInRegistries.MENU, LFC.id("nutrition"), NUTRITION);
        Registry.register(BuiltInRegistries.MENU, LFC.id("climate"), CLIMATE);
        PayloadTypeRegistry.serverboundPlay().register(Switch.TYPE, Switch.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Stack.TYPE, Stack.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Return.TYPE, Return.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Switch.TYPE, (packet, context) -> switchPage(context.player(), packet));
        ServerPlayNetworking.registerGlobalReceiver(Stack.TYPE, (packet, context) -> stackFood(context.player(), packet));
    }

    private static void switchPage(ServerPlayer player, Switch packet)
    {
        if (packet.page() < 0 || packet.page() >= Page.values().length || player.containerMenu.containerId != packet.containerId()
            || !(player.containerMenu instanceof InventoryMenu || player.containerMenu instanceof SurvivalInfoMenu)) return;
        final Page page = Page.values()[packet.page()];
        if (player.containerMenu instanceof SurvivalInfoMenu current && current.page == page) return;
        if (page == Page.INVENTORY || page == Page.BOOK)
        {
            if (!(player.containerMenu instanceof SurvivalInfoMenu)) return;
            player.closeContainer();
            ServerPlayNetworking.send(player, new Return(packet.containerId(), packet.page()));
            return;
        }
        // Vanilla openMenu closes non-inventory menus. The native player crafting menu needs an
        // explicit close first so its cursor and 2x2 inputs are returned instead of being stranded.
        if (player.containerMenu instanceof InventoryMenu) player.doCloseContainer();
        player.openMenu(new SimpleMenuProvider((id, inventory, owner) -> new SurvivalInfoMenu(id, inventory, page), Component.translatable(page.title)));
    }

    static void stackFood(ServerPlayer player, Stack packet)
    {
        if (!player.canInteractWithLevel()) return;
        if (!(player.containerMenu instanceof SurvivalInfoMenu menu) || !menu.stillValid(player) || menu.containerId != packet.containerId()
            || packet.slotIndex() < 0 || packet.slotIndex() >= menu.slots.size()) return;
        final Slot targetSlot = menu.getSlot(packet.slotIndex());
        if (!targetSlot.mayPickup(player)) return;
        final ItemStack target = targetSlot.getItem();
        final SurvivalFood food = target.get(SurvivalFood.TYPE);
        if (target.isEmpty() || food == null || !targetSlot.mayPlace(target) || Survival.isRotten(player.level(), target)) return;
        int remaining = Math.min(target.getMaxStackSize(), targetSlot.getMaxStackSize(target)) - target.getCount();
        if (remaining <= 0) return;
        final List<Slot> candidates = new ArrayList<>();
        for (Slot slot : menu.slots)
        {
            if (slot == targetSlot || !slot.mayPickup(player)) continue;
            final ItemStack stack = slot.getItem();
            if (stack.get(SurvivalFood.TYPE) != null && !Survival.isRotten(player.level(), stack)
                && SurvivalFoodStacking.compatible(target, stack)) candidates.add(slot);
        }
        candidates.sort(Comparator.comparingInt(slot -> slot.getItem().getCount()));
        long oldest = food.creationDate();
        for (Slot slot : candidates)
        {
            if (remaining <= 0) break;
            final ItemStack stack = slot.getItem();
            final SurvivalFood other = stack.get(SurvivalFood.TYPE);
            final int moved = Math.min(remaining, stack.getCount());
            oldest = Math.min(oldest, other.creationDate());
            stack.shrink(moved); target.grow(moved); remaining -= moved; slot.setChanged();
        }
        if (target.getCount() > 0 && oldest != food.creationDate())
            target.set(SurvivalFood.TYPE, food.withDate(oldest, food.sealedAt()));
        targetSlot.setChanged();
        menu.slotsChanged(player.getInventory());
        menu.broadcastChanges();
    }

    record Switch(int containerId, int page) implements CustomPacketPayload
    {
        static final Type<Switch> TYPE = new Type<>(LFC.id("switch_inventory_tab"));
        static final StreamCodec<ByteBuf, Switch> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Switch::containerId,
            ByteBufCodecs.VAR_INT, Switch::page, Switch::new);
        @Override public Type<Switch> type() { return TYPE; }
    }
    record Return(int containerId, int page) implements CustomPacketPayload
    {
        static final Type<Return> TYPE = new Type<>(LFC.id("return_inventory_tab"));
        static final StreamCodec<ByteBuf, Return> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Return::containerId,
            ByteBufCodecs.VAR_INT, Return::page, Return::new);
        @Override public Type<Return> type() { return TYPE; }
    }
    record Stack(int containerId, int slotIndex) implements CustomPacketPayload
    {
        static final Type<Stack> TYPE = new Type<>(LFC.id("stack_info_food"));
        static final StreamCodec<ByteBuf, Stack> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Stack::containerId,
            ByteBufCodecs.VAR_INT, Stack::slotIndex, Stack::new);
        @Override public Type<Stack> type() { return TYPE; }
    }
    private SurvivalInfoMenus() {}
}

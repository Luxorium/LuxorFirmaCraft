/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

final class SurvivalGuideLookup
{
    private static ItemStack last = ItemStack.EMPTY;
    private static ItemStack lastHeld = ItemStack.EMPTY;
    private static FieldGuideBook.ItemLink link;
    private static int ticks;

    static void register()
    {
        ResourceManagerHelper.get(net.minecraft.server.packs.PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override public net.minecraft.resources.Identifier getFabricId() { return LFC.id("guide_lookup"); }
            @Override public void onResourceManagerReload(net.minecraft.server.packs.resources.ResourceManager resources)
            {
                FieldGuideClient.invalidateLookup();
                last = ItemStack.EMPTY;
                lastHeld = ItemStack.EMPTY;
                link = null;
                ticks = 0;
            }
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof AbstractContainerScreen<?>)
                ScreenEvents.afterExtract(screen).register((ignored, gui) -> draw(gui, gui.mouseX(), gui.mouseY()));
        });
        ClientTickEvents.END_CLIENT_TICK.register(SurvivalGuideLookup::tick);
        HudElementRegistry.addLast(LFC.id("guide_lookup"), gui -> {
            final Minecraft client = Minecraft.getInstance();
            if (client.gui.screen() == null && !client.gui.hud.isHidden()) draw(gui, gui.guiWidth() / 2 + 96, gui.guiHeight() / 2 + 12);
        });
    }

    private static void tick(Minecraft client)
    {
        if (client.player == null || client.level == null || client.gui.screen() instanceof FieldGuideClient
            || (client.gui.screen() == null && client.gui.hud.isHidden()))
        {
            last = ItemStack.EMPTY;
            lastHeld = ItemStack.EMPTY;
            link = null;
            ticks = 0;
            return;
        }
        if (!SurvivalHudConfig.guideLinks && client.player.getInventory().countItem(LFC.item("field_guide")) == 0)
        {
            last = ItemStack.EMPTY;
            lastHeld = ItemStack.EMPTY;
            link = null;
            ticks = 0;
            return;
        }
        final ItemStack current = candidate(client);
        final ItemStack held = client.gui.screen() == null ? client.player.getMainHandItem() : ItemStack.EMPTY;
        if (!ItemStack.isSameItemSameComponents(current, last) || !ItemStack.isSameItemSameComponents(held, lastHeld))
        {
            last = current.copy();
            lastHeld = held.copy();
            link = null;
            ticks = 0;
            if (!current.isEmpty()) link = FieldGuideClient.findItem(current);
            if (link == null && !held.isEmpty() && !ItemStack.isSameItemSameComponents(current, held))
                link = FieldGuideClient.findItem(held);
        }
        if (link == null || !controlDown()) { ticks = 0; return; }
        if (++ticks < 20) return;
        final FieldGuideBook.ItemLink selected = link;
        last = ItemStack.EMPTY;
        lastHeld = ItemStack.EMPTY;
        link = null;
        ticks = 0;
        if (client.gui.screen() instanceof AbstractContainerScreen<?>) client.player.closeContainer();
        FieldGuideClient.openItem(selected);
    }

    private static ItemStack candidate(Minecraft client)
    {
        final var screen = client.gui.screen();
        if (screen instanceof AbstractContainerScreen<?> container)
        {
            final double x = client.mouseHandler.getScaledXPos(client.getWindow());
            final double y = client.mouseHandler.getScaledYPos(client.getWindow());
            for (var child : container.children())
                if (child instanceof SlotGroup group)
                    for (SlotWidget slot : group.children())
                        if (slot.isVisible() && slot.isActive() && x >= slot.getX() && x < slot.getX() + slot.getWidth()
                            && y >= slot.getY() && y < slot.getY() + slot.getHeight()) return slot.slot().getItem();
            return ItemStack.EMPTY;
        }
        if (screen != null) return ItemStack.EMPTY;
        if (client.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK)
        {
            final var state = client.level.getBlockState(hit.getBlockPos());
            final ItemStack target = state.getCloneItemStack(client.level, hit.getBlockPos(), false);
            if (!target.isEmpty()) return target;
        }
        return client.player.getMainHandItem();
    }

    private static boolean controlDown()
    {
        return InputConstants.isKeyDown(InputConstants.KEY_LCONTROL) || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL)
            || InputConstants.isKeyDown(InputConstants.KEY_LGUI) || InputConstants.isKeyDown(InputConstants.KEY_RGUI);
    }

    private static void draw(GuiGraphicsExtractor gui, int mouseX, int mouseY)
    {
        if (link == null) return;
        final int x = Math.clamp(mouseX - 32, 3, Math.max(3, gui.guiWidth() - 20));
        final int y = Math.clamp(mouseY - 7, 3, Math.max(3, gui.guiHeight() - 20));
        gui.nextStratum();
        gui.fill(x - 2, y - 2, x + 18, y + 18, 0x99000000);
        gui.item(new ItemStack(LFC.item("field_guide")), x, y);
        if (ticks > 0) gui.fill(x - 2, y + 18, x - 2 + ticks, y + 20, 0xff44dd66);
    }
}

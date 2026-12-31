/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.component.ItemContainerContents;

final class CastingClient extends AbstractContainerScreen<CastingMenu>
{
    static void register()
    {
        final MenuScreens.ScreenConstructor<CastingMenu, CastingClient> screen = CastingClient::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("vessel"), screen);
        ItemTooltipCallback.EVENT.register((stack, context, flag, tooltip) -> {
            final Casting.Charge charge = stack.get(Casting.METAL);
            final var level = Minecraft.getInstance().level;
            if (charge == null || level == null) return;
            final boolean vessel = Casting.isVessel(stack);
            final boolean molten = charge.molten(level.getGameTime(), vessel);
            final Casting.Recipe recipe = Casting.recipe(stack, charge.metal());
            tooltip.add(Component.translatable("tfc.tooltip.fluid_units_and_capacity_of", charge.amount(),
                recipe == null ? Casting.CAPACITY : recipe.amount(), metal(charge.metal())));
            tooltip.add(Component.translatable("tfc.tooltip.temperature_celsius", (int) charge.temperature(level.getGameTime(), vessel))
                .append(Component.translatable(molten ? "tfc.tooltip.molten" : "tfc.tooltip.solid"))
                .withStyle(molten ? ChatFormatting.GOLD : ChatFormatting.GRAY));
            if (!molten && recipe != null && charge.amount() == recipe.amount())
                tooltip.add(Component.literal("Sneak + use to release").withStyle(ChatFormatting.GREEN));
        });
    }

    private static Component metal(String name)
    {
        return Component.translatable("fluid.tfc.metal." + name);
    }

    private final Identifier texture;

    private CastingClient(CastingMenu menu, Inventory inventory, Component title)
    {
        super(menu, inventory, title);
        texture = LFC.id(menu.pouring ? "textures/gui/single_inventory.png" : "textures/gui/small_inventory.png");
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics)
    {
        super.extractBackground(graphics);
        graphics.blit(GuiPipeline.TEXTURED, texture, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics)
    {
        super.extractLabels(graphics);
        if (menu.pouring)
        {
            final Casting.Charge charge = menu.held().get(Casting.METAL);
            if (charge == null) return;
            final boolean vessel = Casting.isVessel(menu.held());
            final long now = minecraft.level.getGameTime();
            final Component label = Component.translatable("tfc.tooltip.fluid_units_of", charge.amount(), metal(charge.metal()));
            line(graphics, label, 21, 0xff443225);
            final Component temperature = Component.translatable("tfc.tooltip.temperature_celsius", (int) charge.temperature(now, vessel))
                .append(Component.translatable(charge.molten(now, vessel) ? "tfc.tooltip.molten" : "tfc.tooltip.solid"));
            line(graphics, temperature, 56, 0xff7c3217);
        }
        else if (!menu.contents.isEmpty())
        {
            final var alloy = Casting.ingredients(ItemContainerContents.fromItems(menu.contents.getItems()), 1400);
            if (alloy == null)
                line(graphics, Component.literal("Too full or above 1400°C"), 61, 0xff8a231c);
            else
                line(graphics, Component.translatable("tfc.tooltip.fluid_units_of", alloy.amount(), metal(alloy.result())), 61, 0xff443225);
        }
    }

    private void line(GuiGraphicsExtractor graphics, Component label, int y, int color)
    {
        final var text = font.substrByWidth(label, 164);
        graphics.text(font, net.minecraft.locale.Language.getInstance().getVisualOrder(text), (imageWidth - font.width(text)) / 2, y, color, false);
    }
}

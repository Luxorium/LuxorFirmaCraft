/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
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

final class CastingClient extends AbstractContainerScreen<CastingMenu>
{
    static void register()
    {
        ClientPlayNetworking.registerGlobalReceiver(MetallurgyRecipes.Sync.TYPE, (packet, context) -> { MetallurgyRecipes.accept(packet); ItemLooksClient.accept(packet.heating()); });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> MetallurgyRecipes.clear());
        final MenuScreens.ScreenConstructor<CastingMenu, CastingClient> screen = CastingClient::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("small_vessel_inventory"), screen);
        final MenuScreens.ScreenConstructor<CastingMenu, CastingClient> alloyScreen = CastingClient::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("mold_like_alloy"), alloyScreen);
        ItemTooltipCallback.EVENT.register((stack, context, flag, tooltip) -> {
            final Casting.Charge charge = stack.get(Casting.METAL);
            final var level = Minecraft.getInstance().level;
            if (charge == null || level == null) return;
            final boolean vessel = Casting.isVessel(stack);
            final boolean molten = charge.molten(level, level.getGameTime(), vessel);
            final Casting.Recipe recipe = Casting.recipe(level, stack, charge.metal(level));
            final int capacity = vessel ? TFCConfig.server(level).smallVesselCapacity.get() : Casting.moldCapacity(TFCConfig.server(level), stack);
            tooltip.add(capacity > 0
                ? Component.translatable("tfc.tooltip.fluid_units_and_capacity_of", charge.amount(),
                    Math.max(capacity, charge.amount()), metal(charge.metal(level)))
                : Component.translatable("tfc.tooltip.fluid_units_of", charge.amount(), metal(charge.metal(level))));
            tooltip.add(Component.translatable("tfc.tooltip.temperature_celsius", (int) charge.temperature(level, level.getGameTime(), vessel))
                .append(Component.translatable(molten ? "tfc.tooltip.molten" : "tfc.tooltip.solid"))
                .withStyle(molten ? ChatFormatting.GOLD : ChatFormatting.GRAY));
            final var held = stack.get(net.minecraft.core.component.DataComponents.CONTAINER);
            if (vessel && held != null && held.nonEmptyItemCopyStream().findAny().isPresent())
                tooltip.add(Component.translatable("tfc.tooltip.small_vessel.still_has_unmelted_items").withStyle(ChatFormatting.RED));
            if (!molten && recipe != null && charge.amount() == recipe.amount())
                tooltip.add(Component.translatable("tfc.fabric.casting.release",
                    Minecraft.getInstance().options.keyShift.getTranslatedKeyMessage(),
                    Minecraft.getInstance().options.keyUse.getTranslatedKeyMessage()).withStyle(ChatFormatting.GREEN));
        });
    }

    private static Component metal(String name)
    {
        final var id = MetalAlloy.fluidId(name);
        if (id == null) return Component.literal(name);
        if (id.getNamespace().equals("tfc") && id.getPath().startsWith("metal/"))
            return Component.translatable("fluid.tfc.metal." + id.getPath().substring(6));
        final var fluid = net.minecraft.core.registries.BuiltInRegistries.FLUID.getOptional(id).orElse(null);
        return fluid == null ? Component.literal(id.toString()) : PotteryJug.fluidName(fluid);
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
            final var level = minecraft.level;
            final long now = level.getGameTime();
            final Component label = Component.translatable("tfc.tooltip.fluid_units_of", charge.amount(), metal(charge.metal(level)));
            line(graphics, label, 21, 0xff443225);
            final Component temperature = Component.translatable("tfc.tooltip.temperature_celsius", (int) charge.temperature(level, now, vessel))
                .append(Component.translatable(charge.molten(level, now, vessel) ? "tfc.tooltip.molten" : "tfc.tooltip.solid"));
            line(graphics, temperature, 56, 0xff7c3217);
            final var target = menu.contents.getItem(0);
            if (target.getItem() instanceof MoldItem && Casting.capacity(level, target, charge.metal(level)) == 0)
                line(graphics, Component.translatable("tfc.tooltip.mold.fluid_incompatible"), 65, 0xff8a231c);
        }
    }

    private void line(GuiGraphicsExtractor graphics, Component label, int y, int color)
    {
        final var text = font.substrByWidth(label, 164);
        graphics.text(font, net.minecraft.locale.Language.getInstance().getVisualOrder(text), (imageWidth - font.width(text)) / 2, y, color, false);
    }
}

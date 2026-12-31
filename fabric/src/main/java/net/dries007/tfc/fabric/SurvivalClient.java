/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Locale;

import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudStatusBarHeightRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class SurvivalClient
{
    private static final Identifier WATER = LFC.id("water_bar");
    private static int cooldown;

    public static void register()
    {
        HudElementRegistry.attachElementAfter(VanillaHudElements.FOOD_BAR, WATER, SurvivalClient::waterBar);
        HudStatusBarHeightRegistry.addRight(WATER, player -> visible(player) ? 10 : 0);
        ItemTooltipCallback.EVENT.register((stack, context, flag, tooltip) -> describe(stack, tooltip));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (cooldown > 0) cooldown--;
            if (client.player != null && client.gui.screen() == null && !client.isPaused() && client.options.keyUse.isDown()
                && cooldown == 0 && Survival.thirst(client.player) < 100 && Survival.facingWater(client.player)
                && ClientPlayNetworking.canSend(Survival.Drink.TYPE))
            {
                ClientPlayNetworking.send(new Survival.Drink());
                cooldown = 11;
            }
        });
    }

    private static boolean visible(Player player)
    {
        return !player.isCreative() && !player.isSpectator();
    }

    private static void waterBar(GuiGraphicsExtractor graphics)
    {
        final Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.getCameraEntity() != client.player || !visible(client.player)) return;
        final float thirst = Survival.thirst(client.player);
        final int y = graphics.guiHeight() - HudStatusBarHeightRegistry.getHeight(WATER);
        final int color = thirst < 20 ? 0xffff7955 : 0xff27aeef;
        for (int i = 0; i < 10; i++)
        {
            final int x = graphics.guiWidth() / 2 + 84 - i * 8;
            final int edge = 0xff142333;
            graphics.fill(x + 2, y, x + 5, y + 8, edge);
            graphics.fill(x + 1, y + 2, x + 6, y + 7, edge);
            graphics.fill(x, y + 3, x + 7, y + 6, edge);
            final float fill = thirst - 10 * i;
            if (fill > 0)
            {
                graphics.fill(x + 2, y + 4, x + 5, y + 7, color);
                graphics.fill(x + 1, y + 4, x + 6, y + 5, color);
                if (fill > 5)
                {
                    graphics.fill(x + 3, y + 1, x + 4, y + 4, color);
                    graphics.fill(x + 2, y + 3, x + 5, y + 4, color);
                    graphics.fill(x + 2, y + 4, x + 3, y + 5, 0xffd3f9ff);
                }
            }
        }
    }

    private static void describe(ItemStack stack, List<Component> tooltip)
    {
        final Player player = Minecraft.getInstance().player;
        final SurvivalFood.Profile food = SurvivalFood.profile(stack);
        if (player == null || food == null) return;
        final long now = ((AttachmentTarget) player).getAttachedOrElse(Survival.FOOD_CLOCK, 0L);
        final long left = stack.getOrDefault(SurvivalFood.TYPE, SurvivalFood.UNDATED).remaining(food, now);
        if (left <= 0)
        {
            tooltip.add(Component.translatable("tfc.tooltip.food_rotten").withStyle(ChatFormatting.RED));
            return;
        }
        if (left != Long.MAX_VALUE)
        {
            final long minutes = (left + 1_199) / 1_200;
            tooltip.add(Component.translatable("tfc.tooltip.food_expiry_left",
                String.format(Locale.ROOT, "%dh %02dm", minutes / 60, minutes % 60)).withStyle(ChatFormatting.DARK_GREEN));
        }
        if (food.water() > 0)
            tooltip.add(Component.translatable("tfc.tooltip.nutrition_water", Math.round(food.water())).withStyle(ChatFormatting.AQUA));
        for (int i = 0; i < food.nutrients().length; i++)
        {
            if (food.nutrients()[i] > 0)
                tooltip.add(Component.translatable("tfc.enum.nutrient." + SurvivalNutrition.NAMES[i])
                    .append(" +" + food.nutrients()[i]).withStyle(ChatFormatting.GRAY));
        }
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.dries007.tfc.fabric.config.TFCConfig;

final class FamiliarityHud
{
    static boolean visible(Player player, Entity camera, Entity target, boolean hidden)
    {
        return !hidden && player != null && camera instanceof Player && player.isShiftKeyDown() && target != null && player.closerThan(target, 5.0);
    }
    static void draw(GuiGraphicsExtractor graphics)
    {
        final Minecraft mc = Minecraft.getInstance();
        final Player player = mc.player;
        final Entity target = mc.crosshairPickEntity;
        if (!visible(player, mc.getCameraEntity(), target, mc.gui.hud.isHidden())) return;
        final float raw;
        if (target instanceof LivestockAnimal animal) raw = animal.familiarity();
        else if (target instanceof RabbitAnimal rabbit) raw = rabbit.familiarity();
        else if (target instanceof EquineMount equine) raw = equine.tfcAnimal().familiarity;
        else return;
        final float familiarity = Math.clamp(raw, 0, 1);
        final boolean capped = target instanceof LivingEntity animal && !animal.isBaby() && familiarity >= FamiliarityView.cap(target);
        final float stable = TFCConfig.CLIENT_SERVER.familiarityDecayLimit.get().floatValue();
        final int u = capped ? 132 : familiarity >= stable ? 112 : 92;
        final int color = capped ? 0xffff0000 : familiarity >= stable ? 0xffffffff : 0xff808080;
        final var pose = graphics.pose(); pose.pushMatrix();
        pose.translate(graphics.guiWidth() / 2f, graphics.guiHeight() / 2f - 45f); pose.scale(1.5f, 1.5f);
        if (TFCConfig.CLIENT.displayFamiliarityAsPercent.get())
        {
            final String text = String.format(Locale.ROOT, "%.2f", familiarity * 100);
            graphics.text(mc.font, text, -mc.font.width(text) / 2, 0, color, false);
        }
        else
        {
            final var texture = LFC.id("textures/gui/icons/overlay.png");
            graphics.blit(GuiPipeline.TEXTURED, texture, -8, 0, u, 40, 16, 16, 256, 256);
            final int fill = (int) (12 * familiarity);
            if (fill > 0) graphics.blit(GuiPipeline.TEXTURED, texture, -6, 14 - fill, familiarity == 1 ? 114 : 94, 74 - fill, 12, fill, 256, 256);
        }
        if (FamiliarityView.pregnant(target))
        {
            Component line = Component.translatable("tfc.tooltip.animal.pregnant", target.getName());
            graphics.text(mc.font, line, -mc.font.width(line) / 2, -15, 0xffffffff, false);
        }
        pose.popMatrix();
    }
    private FamiliarityHud() {}
}

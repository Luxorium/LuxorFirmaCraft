"""Move TFC's health overlay to Fabric's status bar layout and render extraction API."""
from pathlib import Path
import sys


def generate(source, output):
    path = Path(source) / 'net/dries007/tfc/client/IngameOverlays.java'
    original = path.read_text()
    start = original.index('        float absorption = entity.getAbsorptionAmount();')
    end = original.index('        stack.popPose();', start)
    bars = original[start:end].replace('Mth.clamp', 'Math.clamp').replace('graphics.blit(TEXTURE, 0, 0, ', 'bar(graphics, x, y, ')
    color = original.split('HEALTH_TEXT_SHADOW_COLOR = new Color(', 1)[1].split(')', 1)[0]
    shadow = int.from_bytes(bytes(map(int, color.split(','))), 'big') | 0xff000000
    out = Path(output) / 'net/dries007/tfc/fabric/SurvivalHud.java'
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(original[:original.index('package ')] + '''package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudStatusBarHeightRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.dries007.tfc.config.HealthDisplayStyle;

final class SurvivalHud
{
    private static final Identifier TEXTURE = LFC.id("textures/gui/icons/overlay.png");
    private static final Identifier WATER = LFC.id("water_bar");
    private static final Identifier MOUNT = LFC.id("mount_bar");
    private static final Identifier HEALTH = VanillaHudElements.HEALTH_BAR;
    private static final Identifier FOOD = VanillaHudElements.FOOD_BAR;

    static void register()
    {
        HudElementRegistry.replaceElement(HEALTH, original -> graphics -> {
            final Player player = camera();
            if (player != null) health(graphics, player, HEALTH);
        });
        HudStatusBarHeightRegistry.replaceLeft(HEALTH, original -> player -> camera() == null ? 0 : 10);
        HudElementRegistry.replaceElement(VanillaHudElements.MOUNT_HEALTH, original -> graphics -> {});
        HudStatusBarHeightRegistry.replaceRight(VanillaHudElements.MOUNT_HEALTH, original -> player -> 0);
        HudElementRegistry.attachElementAfter(HEALTH, MOUNT, graphics -> {
            final Player player = camera();
            if (player != null && player.getVehicle() instanceof LivingEntity living) health(graphics, living, MOUNT);
        });
        HudStatusBarHeightRegistry.addLeft(MOUNT, player -> camera() != null && player.getVehicle() instanceof LivingEntity ? 10 : 0);
        HudElementRegistry.replaceElement(FOOD, original -> graphics -> {
            final Player player = camera();
            if (player != null) meter(graphics, FOOD, 0, player.getFoodData().getFoodLevel() / 20f, 0f);
        });
        HudStatusBarHeightRegistry.replaceRight(FOOD, original -> player -> camera() == null ? 0 : 6);
        HudElementRegistry.attachElementAfter(FOOD, WATER, graphics -> {
            final Player player = camera();
            if (player != null) meter(graphics, WATER, 90, Survival.thirst(player) / 100f, Survival.overheat(player));
        });
        HudStatusBarHeightRegistry.addRight(WATER, player -> camera() == null ? 0 : 6);
    }

    private static Player camera()
    {
        final Minecraft client = Minecraft.getInstance();
        return client.gameMode != null && client.gameMode.canHurtPlayer() && client.getCameraEntity() instanceof Player player ? player : null;
    }

    private static void bar(GuiGraphicsExtractor graphics, int x, int y, int u, int v, int width, int height)
    {
        if (width > 0) graphics.blit(GuiPipeline.TEXTURED, TEXTURE, x, y, u, v, width, height, 256, 256);
    }

    private static void meter(GuiGraphicsExtractor graphics, Identifier id, int u, float value, float overheat)
    {
        final int x = graphics.guiWidth() / 2 + 10;
        final int y = graphics.guiHeight() - HudStatusBarHeightRegistry.getHeight(id);
        bar(graphics, x, y, u, 19, 81, 5);
        bar(graphics, x, y, u, 24, (int) (81 * Math.clamp(value, 0, 1)), 5);
        if (overheat > 0) graphics.blit(GuiPipeline.TEXTURED, TEXTURE, x, y, 90, 29, 81, 5, 256, 256,
            (Math.round(overheat * 255) << 24) | 0xffffff);
    }

    private static void health(GuiGraphicsExtractor graphics, LivingEntity entity, Identifier id)
    {
        final int x = graphics.guiWidth() / 2 - 91;
        final int y = graphics.guiHeight() - HudStatusBarHeightRegistry.getHeight(id);
        final float maxHealth = entity.getMaxHealth();
        bar(graphics, x, y, 0, 0, 81, 9);
''' + bars + '''
        // Nutrition already adjusts the synchronized maximum health attribute.
        final String text = HealthDisplayStyle.TFC.format(currentHealth, maxHealth);
        final var font = Minecraft.getInstance().font;
        final int left = x + 41 - font.width(text) / 2;
        graphics.text(font, text, left + 1, y + 1, SHADOW, false);
        graphics.text(font, text, left, y + 1, 0xffffffff, false);
    }
}
'''.replace('SHADOW', hex(shadow)))


if __name__ == '__main__':
    generate(*sys.argv[1:])

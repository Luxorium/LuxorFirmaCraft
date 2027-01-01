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
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudStatusBarHeightRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

final class SurvivalHud
{
    private static final Identifier TEXTURE = LFC.id("textures/gui/icons/overlay.png");
    private static final Identifier WATER = LFC.id("water_bar");
    private static final Identifier MOUNT = LFC.id("mount_bar");
    private static final Identifier HEALTH = VanillaHudElements.HEALTH_BAR;
    private static final Identifier FOOD = VanillaHudElements.FOOD_BAR;

    static void register()
    {
        SurvivalHudConfig.load();
        HudElementRegistry.replaceElement(HEALTH, original -> conditional(original, () -> !SurvivalHudConfig.health, graphics -> {
            final Player player = camera();
            if (player != null) health(graphics, player, HEALTH);
        }));
        HudStatusBarHeightRegistry.replaceLeft(HEALTH, original -> player -> !SurvivalHudConfig.health
            ? original.getStatusBarHeight(player) : camera() == null ? 0 : 10);
        HudElementRegistry.replaceElement(VanillaHudElements.MOUNT_HEALTH, original -> conditional(original,
            () -> !SurvivalHudConfig.health, graphics -> {}));
        HudStatusBarHeightRegistry.replaceRight(VanillaHudElements.MOUNT_HEALTH, original -> player -> !SurvivalHudConfig.health
            ? original.getStatusBarHeight(player) : 0);
        HudElementRegistry.attachElementAfter(HEALTH, MOUNT, graphics -> {
            final Player player = camera();
            if (SurvivalHudConfig.health && player != null && player.getVehicle() instanceof LivingEntity living) health(graphics, living, MOUNT);
        });
        HudStatusBarHeightRegistry.addLeft(MOUNT, player -> SurvivalHudConfig.health && camera() != null && player.getVehicle() instanceof LivingEntity ? 10 : 0);
        HudElementRegistry.replaceElement(FOOD, original -> conditional(original, () -> !SurvivalHudConfig.hunger, graphics -> {
            final Player player = camera();
            if (player != null) meter(graphics, FOOD, 0, player.getFoodData().getFoodLevel() / 20f, 0f);
        }));
        HudStatusBarHeightRegistry.replaceRight(FOOD, original -> player -> !SurvivalHudConfig.hunger
            ? original.getStatusBarHeight(player) : camera() == null ? 0 : 6);
        HudElementRegistry.attachElementBefore(FOOD, WATER, graphics -> {
            final Player player = camera();
            if (SurvivalHudConfig.thirst && player != null) meter(graphics, WATER, 90, Survival.thirst(player) / 100f, Survival.overheat(player));
        });
        HudStatusBarHeightRegistry.addRight(WATER, player -> !SurvivalHudConfig.thirst || camera() == null ? 0 : 6);
        HudElementRegistry.replaceElement(VanillaHudElements.INFO_BAR, original -> conditional(original,
            () -> SurvivalHudConfig.experience || locatorVisible(), graphics -> {}));
        HudElementRegistry.replaceElement(VanillaHudElements.INFO_BAR_FOREGROUND, original -> conditional(original,
            () -> SurvivalHudConfig.experience || locatorVisible(), graphics -> {}));
        HudElementRegistry.replaceElement(VanillaHudElements.EXPERIENCE_LEVEL, original -> conditional(original,
            () -> SurvivalHudConfig.experience, graphics -> {}));
        HudStatusBarHeightRegistry.replaceLeft(VanillaHudElements.INFO_BAR, original -> player -> Math.max(0, original.getStatusBarHeight(player) - bump()));
        HudStatusBarHeightRegistry.replaceRight(VanillaHudElements.INFO_BAR, original -> player -> Math.max(0, original.getStatusBarHeight(player) - bump()));
        HudElementRegistry.attachElementAfter(VanillaHudElements.INFO_BAR_FOREGROUND, LFC.id("vertical_jump_bar"), SurvivalHud::jump);
        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, LFC.id("chisel_mode"), SurvivalHud::chisel);
        HudElementRegistry.addLast(LFC.id("ink_splatter"), SurvivalHud::ink);
        HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, LFC.id("familiarity"), FamiliarityHud::draw);
        HudElementRegistry.attachElementAfter(VanillaHudElements.INFO_BAR_FOREGROUND, LFC.id("fishing_exhaustion"), SurvivalHud::fishing);
    }

    private static HudElement conditional(HudElement original, BooleanSupplier useOriginal, HudElement replacement)
    {
        return new HudElement()
        {
            @Override public void update(DeltaTracker delta) { original.update(delta); replacement.update(delta); }
            @Override public void extractRenderState(GuiGraphicsExtractor graphics)
            {
                (useOriginal.getAsBoolean() ? original : replacement).extractRenderState(graphics);
            }
        };
    }

    private static boolean locatorVisible()
    {
        final var client = Minecraft.getInstance();
        final var player = client.player;
        if (player == null || client.gameMode == null || !player.connection.getWaypointManager().hasWaypoints()) return false;
        final var mount = player.jumpableVehicle();
        if (mount != null && (player.getJumpRidingScale() > 0 || mount.getJumpCooldown() > 0)) return false;
        return !client.gameMode.hasExperience() || player.experienceDisplayStartTick + 100 <= player.tickCount;
    }

    private static int bump()
    {
        if (SurvivalHudConfig.experience || locatorVisible()) return 0;
        final var player = Minecraft.getInstance().player;
        return switch (SurvivalHudConfig.experienceLayout)
        {
            case HOVER -> 0;
            case BUMP -> player != null && (player.jumpableVehicle() != null || player.fishing instanceof PortFishingHook) ? 0 : 6;
            case LEFT_HOTBAR -> 6;
        };
    }

    private static void jump(GuiGraphicsExtractor graphics)
    {
        final var player = Minecraft.getInstance().player;
        if (SurvivalHudConfig.experience || SurvivalHudConfig.experienceLayout != SurvivalHudConfig.ExperienceLayout.LEFT_HOTBAR
            || player == null || !(Minecraft.getInstance().getCameraEntity() instanceof Player)
            || player.jumpableVehicle() == null || Minecraft.getInstance().gui.hud.isHidden()) return;
        final int height = SurvivalHudConfig.health ? 42 : 32;
        final int u = SurvivalHudConfig.health ? 186 : 175;
        final int x = graphics.guiWidth() / 2 - 97;
        final int amount = Math.clamp((int) (player.getJumpRidingScale() * (height + 1)), 0, height);
        bar(graphics, x, graphics.guiHeight() - height, u, 36, 5, height);
        if (amount > 0) bar(graphics, x, graphics.guiHeight() - amount, u + 5, 36 + height - amount, 5, amount);
    }

    private static void fishing(GuiGraphicsExtractor graphics)
    {
        final var client = Minecraft.getInstance();
        final var player = client.player;
        if (player == null || !(client.getCameraEntity() instanceof Player) || client.gui.hud.isHidden()
            || !(player.fishing instanceof PortFishingHook hook)) return;
        if (!SurvivalHudConfig.experience && SurvivalHudConfig.experienceLayout == SurvivalHudConfig.ExperienceLayout.LEFT_HOTBAR)
        {
            final boolean tall = player.getVehicle() instanceof LivingEntity && SurvivalHudConfig.health;
            final int height = tall ? 42 : 32, u = tall ? 164 : 153;
            final int amount = Math.clamp((int) Math.ceil(Math.clamp(hook.exhaustion / 100f, 0f, 1f) * (height + 1)), 0, height);
            final int x = graphics.guiWidth() / 2 - 97;
            bar(graphics, x, graphics.guiHeight() - height, u, 36, 5, height);
            if (amount > 0) bar(graphics, x, graphics.guiHeight() - amount, u + 5, 36 + height - amount, 5, amount);
        }
        else
        {
            final int x = graphics.guiWidth() / 2 - 91, y = graphics.guiHeight() - 29;
            final int amount = Math.clamp((int) Math.ceil(Math.clamp(hook.exhaustion / 100f, 0f, 1f) * 183), 0, 182);
            bar(graphics, x, y, 0, 111, 182, 5);
            if (amount > 0) bar(graphics, x, y, 0, 116, amount, 5);
        }
    }

    private static void chisel(GuiGraphicsExtractor graphics)
    {
        final Minecraft client = Minecraft.getInstance();
        if (client.gui.hud.isHidden() || !(client.getCameraEntity() instanceof Player player)) return;
        final var chisel = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
            Identifier.fromNamespaceAndPath("c", "tools/chisel"));
        if (!player.getMainHandItem().is(chisel)) return;
        final var hammer = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
            Identifier.fromNamespaceAndPath("c", "tools/hammer"));
        final int x = graphics.guiWidth() / 2 + 100, y = graphics.guiHeight() - 21;
        if (!player.getOffhandItem().is(hammer)) bar(graphics, x, y, 60, 58, 20, 20);
        else OreChisel.mode(player).createHotbarIcon((texture, u, v) -> graphics.blit(GuiPipeline.TEXTURED, texture, x, y, u, v, 20, 20, 256, 256));
    }

    private static void ink(GuiGraphicsExtractor graphics)
    {
        final Minecraft client = Minecraft.getInstance();
        final Player player = client.player;
        if (!SurvivalHudConfig.ink || !client.options.getCameraType().isFirstPerson() || player == null) return;
        final Identifier texture;
        if (InkEffects.INK != null && player.hasEffect(InkEffects.INK)) texture = LFC.id("textures/misc/ink_splatter.png");
        else if (InkEffects.GLOW_INK != null && player.hasEffect(InkEffects.GLOW_INK)) texture = LFC.id("textures/misc/glow_ink_splatter.png");
        else return;
        graphics.blit(GuiPipeline.TEXTURED, texture, 0, 0, 0, 0, graphics.guiWidth(), graphics.guiHeight(), 1, 1, 1, 1);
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
        final float modifier = entity instanceof Player player ? SurvivalNutrition.healthMultiplier(player) : 1f;
        final String text = SurvivalHudConfig.healthStyle.format(currentHealth * modifier, maxHealth * modifier);
        final var font = Minecraft.getInstance().font;
        final int left = x + 41 - font.width(text) / 2;
        graphics.text(font, text, left + 1, y + 1, SHADOW, false);
        graphics.text(font, text, left, y + 1, 0xffffffff, false);
    }
}
'''.replace('SHADOW', hex(shadow)))

    climate = (Path(source) / 'net/dries007/tfc/util/climate/KoppenClimateClassification.java').read_text()
    (out.parent / 'KoppenClimateClassification.java').write_text(
        climate.replace('package net.dries007.tfc.util.climate;', 'package net.dries007.tfc.fabric;'))
    day = (Path(source) / 'net/dries007/tfc/util/calendar/Day.java').read_text()
    day = day.replace('package net.dries007.tfc.util.calendar;', 'package net.dries007.tfc.fabric;')
    day = day.replace('import net.dries007.tfc.util.Helpers;', 'import net.dries007.tfc.fabric.util.calendar.Month;\nimport java.util.Locale;')
    day = day.replace('return Helpers.translateEnum(day);', 'return Component.translatable("tfc.enum.day." + day.name().toLowerCase(Locale.ROOT));')
    (out.parent / 'Day.java').write_text(day)


if __name__ == '__main__':
    generate(*sys.argv[1:])

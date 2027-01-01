/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.world.entity.player.Inventory;

public final class KnappingClient extends AbstractContainerScreen<Knapping>
{
    private static final Identifier BACKGROUND = LFC.id("textures/gui/knapping.png");

    static void register()
    {
        final MenuScreens.ScreenConstructor<Knapping, KnappingClient> screen = KnappingClient::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("knapping"), screen);
    }

    private final Identifier tile;
    private final Identifier disabled;
    private final List<Chip> chips = new ArrayList<>();
    private int clicked;
    private int ticks;

    private KnappingClient(Knapping menu, Inventory inventory, Component title)
    {
        super(menu, inventory, title, 176, 186);
        titleLabelY -= 2;
        inventoryLabelY = 92;
        final String base = "textures/gui/knapping/" + BuiltInRegistries.ITEM.getKey(menu.source.getItem()).getPath();
        tile = LFC.id(base + ".png");
        disabled = menu.material.hasOffTexture()
            ? LFC.id(base + "_disabled.png") : null;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics)
    {
        super.extractBackground(graphics);
        graphics.blit(GuiPipeline.TEXTURED, BACKGROUND, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
        for (int i = 0; i < 25; i++)
        {
            final boolean on = menu.pattern.get(i) && (clicked & 1 << i) == 0;
            if (!on && disabled == null) continue;
            final int x = leftPos + 12 + 16 * (i % 5);
            final int y = topPos + 12 + 16 * (i / 5);
            graphics.blit(GuiPipeline.TEXTURED, on ? tile : disabled, x, y, 0, 0, 16, 16, 16, 16);
            if (on && isHovering(x - leftPos, y - topPos, 16, 16, graphics.mouseX(), graphics.mouseY()))
            {
                graphics.fill(x, y, x + 16, y + 16, 0x50ffffff);
            }
        }
        for (Chip chip : chips)
        {
            final int age = ticks - chip.start;
            graphics.pose().pushMatrix().translate(leftPos + chip.x + chip.dx * age,
                topPos + chip.y + chip.dy * age + 0.03f * age * age).rotate(chip.spin * age).scale(chip.scale);
            graphics.blit(GuiPipeline.TEXTURED, tile, -8, -8, 0, 0, 16, 16, 16, 16);
            graphics.pose().popMatrix();
        }
    }

    private record Chip(int start, int x, int y, float dx, float dy, float spin, float scale) {}

    @Override
    protected void containerTick()
    {
        super.containerTick();
        ticks++;
        chips.removeIf(chip -> ticks - chip.start >= 35);
    }

    private boolean chip(MouseButtonEvent event)
    {
        final double x = event.x() - leftPos - 12;
        final double y = event.y() - topPos - 12;
        if (!event.isLeftMouse() || x < 0 || y < 0 || x >= 80 || y >= 80 || !menu.getCarried().isEmpty()) return false;
        final int index = (int) x / 16 + 5 * ((int) y / 16);
        if (menu.pattern.get(index) && (clicked & 1 << index) == 0)
        {
            clicked |= 1 << index;
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, index);
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(menu.material.clickSound()));
            if (TFCConfig.CLIENT.enableScreenParticles.get() && menu.material.spawnsParticles() && minecraft.options.graphicsPreset().get() != GraphicsPreset.FAST
                && minecraft.options.particles().get() != ParticleStatus.MINIMAL)
            {
                final ThreadLocalRandom random = ThreadLocalRandom.current();
                for (int i = random.nextInt(4); i > 0; i--)
                {
                    chips.add(new Chip(ticks, 20 + 16 * (index % 5), 20 + 16 * (index / 5),
                        random.nextFloat(-0.1f, 0.1f), random.nextFloat(1.2f, 1.5f),
                        random.nextBoolean() ? 0.035f : -0.035f, random.nextFloat(0.25f, 0.6f)));
                }
            }
        }
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick)
    {
        return chip(event) || super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy)
    {
        return chip(event) || super.mouseDragged(event, dx, dy);
    }
}

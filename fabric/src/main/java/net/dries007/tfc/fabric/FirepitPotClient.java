/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

final class FirepitPotClient extends AbstractContainerScreen<FirepitPotMenu>
{
    private static final Identifier TEXTURE = LFC.id("textures/gui/fire_pit_cooking_pot.png");
    static void register()
    {
        MenuScreens.ScreenConstructor<FirepitPotMenu, FirepitPotClient> screen = FirepitPotClient::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("pot"), screen);
    }
    FirepitPotClient(FirepitPotMenu menu, Inventory inventory, Component title)
    { super(menu, inventory, title, 176, 186); inventoryLabelY = 92; }
    private FirepitPotData data()
    {
        return minecraft.level != null && minecraft.level.getBlockEntity(menu.pos) instanceof FirepitPotData pot ? pot : null;
    }
    @Override public void extractBackground(GuiGraphicsExtractor graphics)
    {
        super.extractBackground(graphics);
        graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
        int temperature = menu.meters.get(0), heat = Math.clamp(temperature * 51 / 1600, 0, 51);
        if (heat > 0) graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 30, topPos + 76 - heat, 176, 0, 15, 5, 256, 256);
        if (temperature > 0) for (int x = 121; x <= 151; x += 15)
            graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + x, topPos + 58, 192, 0, 13, 13, 256, 256);
        if (menu.boiling.get() != 0)
        {
            int height = (int) Math.ceil((menu.boiling.get() - 1) / 35f * 20f);
            for (int x : new int[] {131, 144})
                if (height > 0) graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + x, topPos + 30 - height, 193, 37 - height, 11, height, 256, 256);
        }
        final FirepitPotData pot = data();
        if (pot == null) return;
        if (pot.visualKind() == 3)
        {
            Identifier texture = Identifier.tryParse(pot.visualTexture());
            if (texture != null)
            {
                DeviceGui.blockTexture(graphics, texture, leftPos + 133, topPos + 33, 20, 6);
                DeviceGui.blockTexture(graphics, texture, leftPos + 131, topPos + 35, 2, 2);
                DeviceGui.blockTexture(graphics, texture, leftPos + 153, topPos + 35, 2, 2);
            }
        }
        else if (pot.visualKind() == 2 || pot.visualKind() == 1 && !pot.visualFluid().isBlank())
        {
            int color = pot.visualKind() == 2 ? pot.visualColor() : DeviceGui.color(pot.visualFluid());
            graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 131, topPos + 33, 208, 0, 24, 6, 256, 256, color);
        }
    }
    @Override public void extractContents(GuiGraphicsExtractor graphics)
    {
        super.extractContents(graphics);
        if (menu.boiling.get() != 0)
        {
            graphics.nextStratum();
            for (int i = 4; i < 9; i++)
            {
                var slot = menu.getSlot(i);
                graphics.fill(leftPos + slot.x, topPos + slot.y, leftPos + slot.x + 16, topPos + slot.y + 16, 0x80404040);
            }
        }
        int x = graphics.mouseX(), y = graphics.mouseY(), temperature = menu.meters.get(0);
        if (temperature > 0 && x >= leftPos + 30 && x < leftPos + 45 && y >= topPos + 25 && y < topPos + 76)
            graphics.setTooltipForNextFrame(font, DeviceGui.heat(temperature), x, y);
        var pot = data();
        if (pot != null && !pot.visualFluid().isBlank() && x >= leftPos + 121 && x < leftPos + 162 && y >= topPos + 30 && y < topPos + 58)
        {
            graphics.setTooltipForNextFrame(font, DeviceGui.fluidTooltip(pot.visualFluid(), menu.fluid.get(), 1000), x, y);
        }
    }
    @Override protected void extractLabels(GuiGraphicsExtractor graphics)
    {
        super.extractLabels(graphics);
        var pot = data();
        Component text = menu.boiling.get() != 0 ? Component.translatable("tfc.tooltip.pot_boiling")
            : menu.finished.get() == 0 ? Component.empty()
            : pot != null && !pot.visualOutput().isEmpty() ? Component.literal(pot.visualOutput().getCount() + "x ").append(pot.visualOutput().getHoverName())
            : Component.translatable("tfc.tooltip.pot_finished");
        graphics.text(font, text, 118 - font.width(text) / 2, 80, 0xff404040, false);
    }
}

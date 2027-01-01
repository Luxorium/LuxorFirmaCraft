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

final class FireboxClient extends AbstractContainerScreen<FireboxMenu>
{
    private static final Identifier TEXTURE=LFC.id("textures/gui/firebox.png");
    static void register() { MenuScreens.ScreenConstructor<FireboxMenu,FireboxClient> screen=FireboxClient::new; Registry.register(BuiltInClientRegistries.MENU_SCREEN,LFC.id("firebox"),screen); }
    private FireboxClient(FireboxMenu menu,Inventory inventory,Component title) { super(menu,inventory,title,176,202); inventoryLabelY=108; }
    @Override public void extractBackground(GuiGraphicsExtractor g)
    {
        super.extractBackground(g); g.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos,topPos,0,0,imageWidth,imageHeight,256,256);
        g.blitSprite(GuiPipeline.TEXTURED,LFC.id("container/thermometer"),leftPos+7,topPos+16,17,74);
        int heat=Math.clamp(menu.meters.get(0)*51/1600,0,51);
        if(heat>0) g.blitSprite(GuiPipeline.TEXTURED,LFC.id("container/thermometer_indicator"),leftPos+8,topPos+76-heat,15,5);
    }
    @Override protected void extractLabels(GuiGraphicsExtractor graphics)
    {
        super.extractLabels(graphics);
        if (menu.meters.get(0) <= 0) return;
        int count = menu.meters.get(1), seconds = menu.meters.get(2);
        Component text;
        if (seconds < 0 || count == 0) text = Component.translatable("tfc.tooltip.firebox.no_heat");
        else if (seconds > 0)
        {
            float rate = 1f;
            int month = CalendarDate.DEFAULT_MONTH_LENGTH;
            if (minecraft.player != null)
            {
                var clock = minecraft.player.level().clockManager().getInstance(minecraft.player.level().registryAccess().getOrThrow(net.minecraft.world.clock.WorldClocks.OVERWORLD));
                if (Float.isFinite(clock.rate()) && clock.rate() > 0) rate = clock.rate();
                month = CalendarSystem.clientDate(minecraft.player).map(CalendarDate::daysInMonth).orElse(month);
            }
            text = Component.translatable("tfc.tooltip.firebox.time_to_heat", count, SurvivalClient.timeDelta(Math.round(seconds * 20d * rate), month));
        }
        else text = Component.translatable("tfc.tooltip.firebox.heated", count);
        graphics.text(font, text, 20, 95, 0xff404040, false);
    }
    @Override public void extractContents(GuiGraphicsExtractor graphics)
    {
        super.extractContents(graphics);
        int x = graphics.mouseX(), y = graphics.mouseY(), temperature = menu.meters.get(0);
        if (temperature > 0 && x >= leftPos + 8 && x < leftPos + 23 && y >= topPos + 25 && y < topPos + 76)
            graphics.setTooltipForNextFrame(font, DeviceGui.heat(temperature), x, y);
    }
}

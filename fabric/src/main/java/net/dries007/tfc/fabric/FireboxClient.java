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
    private FireboxClient(FireboxMenu menu,Inventory inventory,Component title) { super(menu,inventory,title,176,202); inventoryLabelY=130; }
    @Override public void extractBackground(GuiGraphicsExtractor g)
    {
        super.extractBackground(g); g.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos,topPos,0,0,imageWidth,imageHeight,256,256);
        g.blitSprite(GuiPipeline.TEXTURED,LFC.id("container/thermometer"),leftPos+7,topPos+16,17,74);
        int heat=Math.clamp(menu.meters.get(0)*51/1600,0,51);
        if(heat>0) g.blitSprite(GuiPipeline.TEXTURED,LFC.id("container/thermometer_indicator"),leftPos+8,topPos+76-heat,15,5);
    }
    @Override protected void extractLabels(GuiGraphicsExtractor g)
    { super.extractLabels(g); g.text(font,menu.meters.get(0)+"°C",25,94,0xff534839,false); g.text(font,menu.meters.get(1)+" blocks",84,94,0xff534839,false); }
}

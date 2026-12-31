/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

final class ScribingClient extends AbstractContainerScreen<ScribingMenu>
{
    private static final Identifier TEXTURE=LFC.id("textures/gui/scribing_table.png");
    private EditBox name;
    private ItemStack previous=ItemStack.EMPTY;
    static void register() { MenuScreens.ScreenConstructor<ScribingMenu,ScribingClient> screen=ScribingClient::new; Registry.register(BuiltInClientRegistries.MENU_SCREEN,LFC.id("scribing_table"),screen); }
    private ScribingClient(ScribingMenu menu,Inventory inventory,Component title) { super(menu,inventory,title,176,166); titleLabelX=60; }
    @Override protected void init() {
        super.init(); name=new EditBox(font,leftPos+62,topPos+24,103,12,Component.translatable("container.repair"));
        name.setBordered(false); name.setMaxLength(50); name.setTextColor(-1); name.setEditable(false);
        name.setResponder(text->{ if(minecraft!=null && minecraft.getConnection()!=null) ClientPlayNetworking.send(new Scribing.Rename(menu.containerId,text)); });
        addRenderableWidget(name); setInitialFocus(name); previous=ItemStack.EMPTY;
    }
    @Override protected void containerTick() {
        super.containerTick(); ItemStack current=menu.getSlot(0).getItem();
        if(!ItemStack.isSameItemSameComponents(current,previous)) {
            previous=current.copy(); name.setEditable(!current.isEmpty()); name.setValue(current.isEmpty()?"":current.getHoverName().getString());
        }
    }
    @Override public void extractBackground(GuiGraphicsExtractor graphics) {
        super.extractBackground(graphics);
        graphics.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos,topPos,0,0,imageWidth,imageHeight,256,256);
        graphics.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos+59,topPos+20,0,menu.getSlot(0).hasItem()?166:182,110,16,256,256);
        if(menu.getSlot(0).hasItem() && !ScribingMenu.ink(menu.getSlot(1).getItem())) graphics.text(font,"×",leftPos+108,topPos+48,0xffcc3333,false);
    }
}

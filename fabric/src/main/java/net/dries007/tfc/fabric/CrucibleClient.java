/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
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

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.item.ItemStack;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

final class CrucibleClient extends AbstractContainerScreen<CrucibleMenu>
{
    private static final Identifier TEXTURE=LFC.id("textures/gui/crucible.png");
    static void register() { Registry.register(BuiltInClientRegistries.MENU_SCREEN,LFC.id("crucible"),(MenuScreens.ScreenConstructor<CrucibleMenu,CrucibleClient>)CrucibleClient::new); }
    private CrucibleClient(CrucibleMenu menu,Inventory inventory,Component title) { super(menu,inventory,title,176,221); inventoryLabelY=128; }
    private int pourDelay;
    /** Holding shift over a mold empties it faster. */
    @Override protected void containerTick()
    {
        super.containerTick();
        if(pourDelay>0) { pourDelay--; return; }
        final var hovered=getHoveredSlot();
        final net.minecraft.world.inventory.Slot hoveredSlot=hovered==null ? null : hovered.slot();
        if(hoveredSlot==null || hoveredSlot.index>=CrucibleData.INPUTS || !InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)) return;
        final ItemStack stack=hoveredSlot.getItem();
        if(!(stack.getItem() instanceof MoldItem) && !Casting.isVessel(stack)) return;
        ClientPlayNetworking.send(new CrucibleMenu.PourFaster(menu.containerId,hoveredSlot.index));
        pourDelay=10;
    }
    @Override public void extractBackground(GuiGraphicsExtractor graphics)
    {
        super.extractBackground(graphics);
        graphics.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos,topPos,0,0,imageWidth,imageHeight,256,256);
        int amount=menu.meters.get(1), metal=menu.meters.get(2)-1;
        int fill=Math.clamp((int)Math.ceil(amount*31d/CrucibleData.CAPACITY),0,31);
        if(fill>0 && metal>=0 && metal<CrucibleData.METAL_NAMES.size())
            graphics.fill(leftPos+97,topPos+124-fill,leftPos+133,topPos+124,PotteryMetalClient.color(CrucibleData.METAL_NAMES.get(metal)));
        int heat=Math.clamp(menu.meters.get(0)*51/1600,0,51);
        if(heat>0) graphics.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos+7,topPos+131-heat,176,0,15,5,256,256);
    }
    @Override protected void extractLabels(GuiGraphicsExtractor graphics)
    {
        int metal=menu.meters.get(2)-1;
        if(metal>=0 && metal<CrucibleData.METAL_NAMES.size())
            graphics.text(font,Component.translatable("fluid.tfc.metal."+CrucibleData.METAL_NAMES.get(metal)),10,11,0xff303030,false);
        graphics.text(font,menu.meters.get(0)+"°C",95,67,0xff534839,false);
        graphics.text(font,menu.meters.get(1)+" mB",95,79,0xff534839,false);
    }
}

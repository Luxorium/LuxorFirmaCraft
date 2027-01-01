/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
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
    private int pourDelay, scrollPos;
    private boolean scrollPress;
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
        int amount=menu.amount(), metal=menu.meters.get(2)-1;
        int fill=Math.clamp((int)Math.ceil(amount*31d/Math.max(1, TFCConfig.CLIENT_SERVER.crucibleCapacity.get())),0,31);
        if(fill>0 && metal>=0 && metal<CrucibleData.METAL_NAMES.size())
        {
            var fluid = net.minecraft.core.registries.BuiltInRegistries.FLUID.getOptional(LFC.id("metal/"+CrucibleData.METAL_NAMES.get(metal)));
            fluid.ifPresent(value -> DeviceGui.fluid(graphics,net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(value),leftPos+97,topPos+124-fill,36,fill));
        }
        int heat=Math.clamp(menu.meters.get(0)*51/1600,0,51);
        if(heat>0) graphics.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos+7,topPos+131-heat,176,0,15,5,256,256);
        graphics.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos+154,topPos+11+scrollPos,176,7,12,15,256,256);
    }
    @Override protected void extractLabels(GuiGraphicsExtractor graphics)
    {
        if (minecraft.level == null || !(minecraft.level.getBlockEntity(menu.pos) instanceof CrucibleData data)) return;
        var alloy = data.clientAlloy();
        int metal = menu.meters.get(2)-1;
        if (alloy.amount() <= 0 || metal < 0 || metal >= CrucibleData.METAL_NAMES.size()) return;
        var title = Component.translatable("fluid.tfc.metal."+CrucibleData.METAL_NAMES.get(metal)).withStyle(net.minecraft.ChatFormatting.UNDERLINE);
        graphics.text(font,title,10,11,0xff000000,false);
        var contents = alloy.content().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey()).toList();
        int start = Math.max(0,(int)Math.floor((contents.size()-3)/49d*(scrollPos+1)));
        for(int i=start; i<contents.size() && i<start+3; i++)
        {
            var entry=contents.get(i); var id=MetalAlloy.fluidId(entry.getKey());
            if(id==null) continue;
            var name=Component.translatable("fluid."+id.getNamespace()+"."+id.getPath().replace('/','.'));
            int y=22+(i-start)*18;
            graphics.text(font,font.plainSubstrByWidth(name.getString(),141)+":",10,y,0xff404040,false);
            double units=entry.getValue();
            var amount=units<1 ? Component.translatable("tfc.tooltip.less_than_one_fluid_units") : Component.translatable("tfc.tooltip.fluid_units",Math.round(units));
            var line=Component.translatable("tfc.tooltip.crucible_content_line",amount,String.format(java.util.Locale.ROOT,"%2.1f",Math.round(1000*units/alloy.amount())/10f));
            graphics.text(font,line,10,y+9,0xff404040,false);
        }
    }
    @Override public void extractContents(GuiGraphicsExtractor graphics)
    {
        super.extractContents(graphics);
        int x=graphics.mouseX(),y=graphics.mouseY(),temperature=menu.meters.get(0);
        if(temperature>0 && x>=leftPos+7 && x<leftPos+22 && y>=topPos+80 && y<topPos+131)
            graphics.setTooltipForNextFrame(font,DeviceGui.heat(temperature),x,y);
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick)
    {
        if(event.isLeftMouse() && event.x()>=leftPos+154 && event.x()<=leftPos+165 && event.y()>=topPos+11+scrollPos && event.y()<=topPos+26+scrollPos)
        { scrollPress=true; return true; }
        return super.mouseClicked(event,doubleClick);
    }
    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event,double dx,double dy)
    {
        if(scrollPress) { scrollPos=Math.clamp((int)event.y()-topPos-18,0,49); return true; }
        return super.mouseDragged(event,dx,dy);
    }
    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event)
    {
        if(scrollPress && event.isLeftMouse()) { scrollPress=false; return true; }
        return super.mouseReleased(event);
    }
}

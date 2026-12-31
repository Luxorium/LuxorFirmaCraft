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

final class BlastFurnaceClient extends AbstractContainerScreen<BlastFurnaceMenu>
{
    private static final Identifier TEXTURE=LFC.id("textures/gui/blast_furnace.png");
    static void register() { MenuScreens.ScreenConstructor<BlastFurnaceMenu,BlastFurnaceClient> c=BlastFurnaceClient::new; Registry.register(BuiltInClientRegistries.MENU_SCREEN,LFC.id("blast_furnace"),c); }
    private BlastFurnaceClient(BlastFurnaceMenu menu,Inventory inv,Component title) { super(menu,inv,title,176,186); inventoryLabelY=112; }
    @Override public void extractBackground(GuiGraphicsExtractor g)
    {
        super.extractBackground(g); g.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos,topPos,0,0,imageWidth,imageHeight,256,256);
        int cap=menu.meters.get(0),heat=Math.clamp(menu.meters.get(1)*51/1600,0,51);
        if(heat>0) g.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos+8,topPos+76-heat,176,0,15,5,256,256);
        meter(g,42,216,cap,menu.meters.get(2)); meter(g,124,206,cap,menu.meters.get(3));
        var client=net.minecraft.client.Minecraft.getInstance();
        if(client.level!=null && client.level.getBlockEntity(menu.pos) instanceof BlastFurnaceData data && !data.outputVariant().isBlank())
        {
            int height=Math.clamp((int)Math.ceil(31d*menu.meters.get(4)/Math.max(1,menu.meters.get(6))),0,31);
            var model=client.getModelManager().getFluidStateModelSet().get(data.outputVariant().getFluid().defaultFluidState());
            if(height>0 && model!=null && model.stillMaterial()!=null)
            {
                int x=leftPos+70,y=topPos+84-height; g.enableScissor(x,y,x+36,topPos+84);
                int color=net.fabricmc.fabric.api.transfer.v1.client.fluid.FluidVariantRendering.getColor(data.outputVariant());
                if((color&0xff000000)==0) color|=0xff000000;
                for(int dx=0;dx<36;dx+=16) for(int dy=0;dy<height;dy+=16) g.blitSprite(GuiPipeline.TEXTURED,model.stillMaterial().sprite(),x+dx,y+dy,16,16,color);
                g.disableScissor();
            }
        }
    }
    private void meter(GuiGraphicsExtractor g,int x,int u,int capacity,int count)
    {
        if(capacity<=0) { g.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos+x,topPos+22,246,0,10,66,256,256); return; }
        int maximum=Math.max(1,menu.meters.get(5));
        int empty=(int)Math.clamp(64L*capacity/maximum,0,64),fill=(int)Math.clamp(64L*count/maximum,0,empty);
        g.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos+x,topPos+22+64-empty,236,0,10,1+empty-fill,256,256);
        if(fill>0) g.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos+x,topPos+22+65-fill,u,1,10,fill,256,256);
    }
    @Override protected void extractLabels(GuiGraphicsExtractor g) { super.extractLabels(g); g.text(font,menu.meters.get(4)+" mB",68,91,0xff534839,false); }
}

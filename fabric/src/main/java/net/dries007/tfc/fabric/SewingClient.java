/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

/** Sewing board; pattern selection and every grid mutation are validated by the server menu. */
final class SewingClient extends AbstractContainerScreen<SewingMenu>
{
    private static final Identifier TEXTURE=LFC.id("textures/gui/sewing.png");
    private boolean showRecipes;
    boolean showingRecipes() { return showRecipes; }
    static void register() { MenuScreens.ScreenConstructor<SewingMenu,SewingClient> screen=SewingClient::new; Registry.register(BuiltInClientRegistries.MENU_SCREEN,LFC.id("sewing_table"),screen); }
    private SewingClient(SewingMenu menu,Inventory inventory,Component title) { super(menu,inventory,title,176,196); inventoryLabelY=102; titleLabelY=5; }
    @Override protected void init() {
        super.init();
        addRenderableWidget(new SewingButton(125, 13, SewingMenu.DARK, "dark_cloth"));
        addRenderableWidget(new SewingButton(150, 13, SewingMenu.LIGHT, "light_cloth"));
        addRenderableWidget(new SewingButton(125, 38, SewingMenu.REMOVE, "remove_stitch"));
        addRenderableWidget(new SewingButton(150, 38, SewingMenu.NEEDLE, "stitch"));
        addRenderableWidget(new SewingButton(135, 63, SewingMenu.SHOW_RECIPES, "select_recipe"));
    }

    private final class SewingButton extends Button
    {
        private final int action;

        SewingButton(int x, int y, int action, String key)
        {
            super(leftPos + x, topPos + y, 20, action == SewingMenu.SHOW_RECIPES ? 18 : 20,
                Component.translatable("tfc.tooltip.sewing." + key), button -> {
                    if (action == SewingMenu.SHOW_RECIPES) showRecipes = !showRecipes;
                    if (action != SewingMenu.SHOW_RECIPES || showRecipes) press(action);
                }, DEFAULT_NARRATION);
            this.action = action;
        }

        @Override protected void extractContents(GuiGraphicsExtractor graphics)
        {
            boolean recipes = action == SewingMenu.SHOW_RECIPES;
            boolean selected = recipes ? showRecipes : menu.data.get(0) == action;
            int v = (recipes ? 96 : action * 40) + (isHovered() || isFocused() || selected ? getHeight() : 0);
            graphics.blit(GuiPipeline.TEXTURED, TEXTURE, getX(), getY(), recipes ? 192 : 236, v, getWidth(), getHeight(), 256, 256);
            int remaining = switch (action)
            {
                case SewingMenu.DARK -> menu.availableDark();
                case SewingMenu.LIGHT -> menu.availableLight();
                case SewingMenu.NEEDLE -> menu.availableYarn();
                default -> -1;
            };
            if (remaining >= 0)
            {
                String text = Integer.toString(Math.min(remaining, 99));
                graphics.text(font, text, getRight() - font.width(text) - 1, getBottom() - 8, remaining == 0 ? 0xff404040 : 0xffffffff, remaining != 0);
            }
            if (isHovered() || isFocused()) graphics.setTooltipForNextFrame(getMessage(), graphics.mouseX(), graphics.mouseY());
        }
    }

    private void press(int button) { if(minecraft.gameMode!=null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId,button); }
    @Override public void extractBackground(GuiGraphicsExtractor graphics) {
        super.extractBackground(graphics);
        graphics.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos,topPos,0,0,imageWidth,imageHeight,256,256);
        for(int i=0;i<32;i++) {
            int mat=menu.material(i), ghost=menu.ghostMaterial(i), x=leftPos+16+(i%8)*12, y=topPos+22+(i/8)*12;
            if(mat>=0) graphics.blit(GuiPipeline.TEXTURED,TEXTURE,x,y,208,mat==0?16:0,12,12,256,256);
            else if(ghost>=0) graphics.blit(GuiPipeline.TEXTURED,TEXTURE,x,y,208,ghost==0?80:64,12,12,256,256);
        }
        for(int i=0;i<45;i++) {
            int stitch=menu.stitch(i), ghost=menu.ghostStitch(i), x=leftPos+14+(i%9)*12, y=topPos+20+(i/9)*12;
            if(stitch!=0 || ghost!=0) graphics.blit(GuiPipeline.TEXTURED,TEXTURE,x,y,192,stitch!=0?0:64,5,5,256,256);
        }
        if(!menu.getSlot(5).getItem().isEmpty()) graphics.item(menu.getSlot(5).getItem(),leftPos+110,topPos+83);
        if(showRecipes) {
            graphics.fill(leftPos+8,topPos+14,leftPos+119,topPos+77,0xe0101010);
            for(int i=0;i<16;i++) { var stack=menu.preview(i); if(!stack.isEmpty()) graphics.item(stack,leftPos+10+(i%6)*16,topPos+16+(i/6)*16); }
            if(menu.recipePage()>0) graphics.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos+74,topPos+48,192,144,16,16,256,256);
            if(menu.recipePage()+1<menu.recipePages()) graphics.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos+90,topPos+48,208,144,16,16,256,256);
        }
    }
    private boolean board(MouseButtonEvent event) {
        if(!event.isLeftMouse() || !menu.getCarried().isEmpty()) return false;
        double x=event.x()-(leftPos+16), y=event.y()-(topPos+22); int mode=menu.data.get(0);
        if((mode==SewingMenu.NEEDLE || mode==SewingMenu.REMOVE) && x>=-4 && x<=100 && y>=-4 && y<=52) {
            int col=(int)Math.round(x/12), row=(int)Math.round(y/12);
            if(col>=0 && col<9 && row>=0 && row<5 && Math.abs(x-col*12)<=4 && Math.abs(y-row*12)<=4) {
                int stitch=row*9+col;
                if(mode==SewingMenu.NEEDLE || menu.stitch(stitch)!=0) { press(SewingMenu.STITCH_BASE+stitch); return true; }
            }
        }
        if((mode==SewingMenu.DARK || mode==SewingMenu.LIGHT || mode==SewingMenu.REMOVE) && x>=0 && x<96 && y>=0 && y<48) { press(SewingMenu.SQUARE_BASE+(int)(x/12)+8*(int)(y/12)); return true; }
        return false;
    }
    @Override public void extractContents(GuiGraphicsExtractor graphics) {
        super.extractContents(graphics);
        if(showRecipes) {
            int x=graphics.mouseX()-leftPos-10, y=graphics.mouseY()-topPos-16;
            if(x>=0 && x<96 && y>=0 && y<48) {
                int index=(x/16)+6*(y/16);
                if(index<16 && !menu.preview(index).isEmpty()) graphics.setTooltipForNextFrame(font,menu.preview(index),graphics.mouseX(),graphics.mouseY());
            }
        }
    }
    @Override public boolean mouseClicked(MouseButtonEvent event,boolean doubleClick) {
        if(showRecipes && event.isLeftMouse()) {
            double x=event.x()-leftPos-10,y=event.y()-topPos-16;
            if(x>=0 && x<96 && y>=0 && y<48) {
                int index=(int)(x/16)+6*(int)(y/16);
                if(index<16 && !menu.preview(index).isEmpty()) { press(SewingMenu.RECIPE_BASE+index); showRecipes=false; }
                else if(index==16 && menu.recipePage()>0) press(SewingMenu.PAGE_BACK);
                else if(index==17 && menu.recipePage()+1<menu.recipePages()) press(SewingMenu.PAGE_NEXT);
                return true;
            }
        }
        return (!showRecipes && board(event))||super.mouseClicked(event,doubleClick);
    }
    @Override public boolean mouseDragged(MouseButtonEvent event,double dx,double dy) { return (!showRecipes && board(event))||super.mouseDragged(event,dx,dy); }
}

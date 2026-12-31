/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

final class NestClient extends AbstractContainerScreen<NestMenu>
{
    private static final Identifier TEXTURE=LFC.id("textures/gui/small_inventory.png");
    static void register()
    {
        MenuScreens.ScreenConstructor<NestMenu,NestClient> screen=NestClient::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN,LFC.id("nest_box"),screen);
        BlockEntityRendererProvider<NestBox.Data,State> renderer=Renderer::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,LFC.id("nest_box"),renderer);
    }
    private NestClient(NestMenu menu,Inventory inventory,Component title) { super(menu,inventory,title,176,166); }
    @Override public void extractBackground(GuiGraphicsExtractor graphics)
    { super.extractBackground(graphics); graphics.blit(GuiPipeline.TEXTURED,TEXTURE,leftPos,topPos,0,0,imageWidth,imageHeight,256,256); }
    static final class State extends BlockEntityRenderState
    {
        final ItemStackRenderState[] eggs={new ItemStackRenderState(),new ItemStackRenderState(),new ItemStackRenderState(),new ItemStackRenderState()};
        float angle;
    }
    private static final class Renderer implements BlockEntityRenderer<NestBox.Data,State>
    {
        private final ItemModelResolver models;
        Renderer(BlockEntityRendererProvider.Context context) { models=context.itemModelResolver(); }
        @Override public State createRenderState() { return new State(); }
        @Override public void extractRenderState(NestBox.Data nest,State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay)
        {
            BlockEntityRenderer.super.extractRenderState(nest,state,partial,camera,overlay);
            state.angle=nest.getLevel()==null?0:(nest.getLevel().getGameTime()+partial)*1.1f;
            for(int i=0;i<4;i++) { state.eggs[i].clear(); if (!nest.inventory.getItem(i).isEmpty()) models.updateForTopItem(state.eggs[i],nest.inventory.getItem(i),ItemDisplayContext.FIXED,nest.getLevel(),null,0); }
        }
        @Override public void submit(State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera)
        {
            pose.pushPose(); pose.translate(.5,.25,.5); pose.scale(.5f,.5f,.5f);
            for(int i=0;i<4;i++) if (!state.eggs[i].isEmpty())
            {
                pose.pushPose(); pose.translate((i%2==0?-1:1)*.33,0,(i<2?-1:1)*.33); pose.rotateDegrees(Axis.YP,state.angle);
                state.eggs[i].submit(pose,collector,state.lightCoords,OverlayTexture.NO_OVERLAY,0); pose.popPose();
            }
            pose.popPose();
        }
    }
}

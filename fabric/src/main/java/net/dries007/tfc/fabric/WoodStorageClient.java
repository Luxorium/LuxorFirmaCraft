/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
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
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

public final class WoodStorageClient
{
    public static void register()
    {
        final BlockEntityRendererProvider<WoodStorageData,PotteryClient.State> shelf = Shelf::new;
        final BlockEntityRendererProvider<WoodStorageData,RackState> rack = Rack::new;
        final BlockEntityRendererProvider<net.minecraft.world.level.block.entity.LecternBlockEntity, net.minecraft.client.renderer.blockentity.state.LecternRenderState> lectern = net.minecraft.client.renderer.blockentity.LecternRenderer::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,LFC.id("lectern"),lectern);
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,LFC.id("shelf"),shelf);
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,LFC.id("tool_rack"),rack);
    }
    private static final class Shelf implements BlockEntityRenderer<WoodStorageData,PotteryClient.State>
    {
        @Override public int getViewDistance() { return 24; }
        private final ItemModelResolver models;
        Shelf(BlockEntityRendererProvider.Context context) { models=context.itemModelResolver(); }
        @Override public PotteryClient.State createRenderState() { return new PotteryClient.State(); }
        @Override public void extractRenderState(WoodStorageData data,PotteryClient.State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay)
        {
            BlockEntityRenderer.super.extractRenderState(data,state,partial,camera,overlay);
            System.arraycopy(data.rotations,0,state.rotations,0,4);
            PotteryClient.extractItems(models,data,state,data::displayed,data.large);
        }
        @Override public void submit(PotteryClient.State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera) { PotteryClient.submitItems(state,pose,collector); }
    }
    private static final class RackState extends BlockEntityRenderState
    {
        final ItemStackRenderState[] items={new ItemStackRenderState(),new ItemStackRenderState(),new ItemStackRenderState(),new ItemStackRenderState()};
        int direction;
    }
    private static final class Rack implements BlockEntityRenderer<WoodStorageData,RackState>
    {
        private static final float[] ANGLES={180,90,0,270};
        private final ItemModelResolver models;
        Rack(BlockEntityRendererProvider.Context context) { models=context.itemModelResolver(); }
        @Override public RackState createRenderState() { return new RackState(); }
        @Override public void extractRenderState(WoodStorageData data,RackState state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay)
        {
            BlockEntityRenderer.super.extractRenderState(data,state,partial,camera,overlay);
            state.direction=data.getBlockState().getValue(WoodToolRack.FACING).get2DDataValue();
            for(int i=0;i<4;i++) { state.items[i].clear(); if(!data.items.get(i).isEmpty()) models.updateForTopItem(state.items[i],data.items.get(i),ItemDisplayContext.FIXED,data.getLevel(),null,i); }
        }
        @Override public void submit(RackState state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera)
        {
            int dir=state.direction;
            for(int i=0;i<4;i++)
            {
                if(state.items[i].isEmpty()) continue;
                float horizontal=i%2==0 ? .25f:.75f, y=i<2 ? .78125f:.28125f;
                float x=dir%2==0 ? horizontal : dir==1 ? .90625f:.09375f;
                float z=dir%2==1 ? horizontal : dir==0 ? .09375f:.90625f;
                pose.pushPose(); pose.translate(x,y,z); pose.rotateDegrees(Axis.YP,ANGLES[dir]); pose.scale(.5f,.5f,.5f);
                state.items[i].submit(pose,collector,state.lightCoords,OverlayTexture.NO_OVERLAY,0); pose.popPose();
            }
        }
    }
}

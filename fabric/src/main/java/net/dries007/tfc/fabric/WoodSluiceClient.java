/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.world.phys.Vec3;

public final class WoodSluiceClient implements BlockEntityRenderer<WoodSluiceData,WoodSluiceClient.State>
{
    private final ItemModelResolver models;
    private WoodSluiceClient(BlockEntityRendererProvider.Context context) { models=context.itemModelResolver(); }
    public static void register()
    {
        BlockEntityRendererProvider<WoodSluiceData,State> renderer=WoodSluiceClient::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,LFC.id("sluice"),renderer);
    }
    static final class State extends BlockEntityRenderState
    {
        final ItemStackRenderState[] items=new ItemStackRenderState[32];
        Direction facing; boolean upper,flowing; int color; float u0,u1,v0,v1,rotation;
        State() { for(int i=0;i<32;i++) items[i]=new ItemStackRenderState(); }
    }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(WoodSluiceData data,State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(data,state,partial,camera,overlay);
        state.upper=data.getBlockState().getValue(WoodSluice.UPPER); state.facing=data.getBlockState().getValue(WoodSluice.FACING);
        state.flowing=state.upper && data.flowing(); state.rotation=data.getLevel()==null ? 0 : (data.getLevel().getGameTime()+partial)*3;
        for(int i=0;i<32;i++) { state.items[i].clear(); var item=data.inventory.get(i); if(state.upper && !item.isEmpty()) models.updateForTopItem(state.items[i],item,ItemDisplayContext.FIXED,data.getLevel(),null,i); }
        if(state.flowing)
        {
            TextureAtlasSprite sprite=Minecraft.getInstance().getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_BLOCKS,Identifier.withDefaultNamespace("block/water_still")));
            state.u0=sprite.getU0();state.u1=sprite.getU1();state.v0=sprite.getV0();state.v1=sprite.getV1();
            state.color=data.getLevel() instanceof BlockAndTintGetter view ? 0xff000000|BiomeColors.getAverageWaterColor(view,data.getBlockPos()) : 0xffffffff;
        }
    }
    @Override public void submit(State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera)
    {
        if(!state.upper) return;
        pose.pushPose(); Direction facing=state.facing;
        if(facing==Direction.NORTH) pose.translate(1,0,1);
        else if(facing==Direction.WEST) { pose.translate(1,0,0); pose.rotateDegrees(Axis.YP,180); }
        else if(facing==Direction.EAST) { pose.translate(0,0,1); pose.rotateDegrees(Axis.YP,180); }
        pose.rotateDegrees(Axis.YP,facing.get2DDataValue()*90f);
        for(int i=0;i<32;i++) if(!state.items[i].isEmpty())
        {
            int step=i/4, across=i%4;
            pose.pushPose(); pose.translate(.125+.25*across,.96875-.0125-.125*step,.15625-.0125+.25*step);
            pose.scale(.3f,.3f,.3f); pose.rotateDegrees(Axis.YP,state.rotation);
            state.items[i].submit(pose,collector,state.lightCoords,OverlayTexture.NO_OVERLAY,0); pose.popPose();
        }
        if(state.flowing)
        {
            int color=state.color,light=state.lightCoords; float u0=state.u0,u1=state.u1,v0=state.v0,v1=state.v1;
            collector.submitCustomGeometry(pose,RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS),(matrix,vertex)->{
                quad(vertex,matrix,new float[]{.05f,1.033f,0, .05f,-.15f,2.45f, .95f,-.15f,2.45f, .95f,1.033f,0},u0,u1,v0,v1,color,light);
                quad(vertex,matrix,new float[]{.05f,.833f,0, .95f,.833f,0, .95f,-.3f,2.45f, .05f,-.3f,2.45f},u0,u1,v0,v1,color,light);
                quad(vertex,matrix,new float[]{.05f,-.15f,2.45f, .05f,1.033f,0, .05f,.833f,0, .05f,-.3f,2.45f},u0,u1,v0,v1,color,light);
                quad(vertex,matrix,new float[]{.95f,1.033f,0, .95f,-.15f,2.45f, .95f,-.3f,2.45f, .95f,.833f,0},u0,u1,v0,v1,color,light);
            });
        }
        pose.popPose();
    }
    private static void quad(VertexConsumer vertex,PoseStack.Pose pose,float[] xyz,float u0,float u1,float v0,float v1,int color,int light)
    {
        float[] uv={u0,v0,u0,v1,u1,v1,u1,v0};
        for(int i=0;i<4;i++) vertex.addVertex(pose,xyz[i*3],xyz[i*3+1],xyz[i*3+2]).setColor(color).setUv(uv[i*2],uv[i*2+1]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,0,0,1);
    }
}

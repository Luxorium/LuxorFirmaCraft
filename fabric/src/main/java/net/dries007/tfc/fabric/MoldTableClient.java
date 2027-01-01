/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.*;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;

final class MoldTableClient implements BlockEntityRenderer<MoldTable.Data,MoldTableClient.State>
{
    static void register()
    {
        BlockEntityRendererProvider<MoldTable.Data,State> table=MoldTableClient::new;
        BlockEntityRendererProvider<CastingChannel.Data,ChannelState> channel=ChannelRenderer::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,LFC.id("mold_table"),table);
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,LFC.id("channel"),channel);
    }
    static class Surface extends BlockEntityRenderState { float u0,u1,v0,v1;int color; }
    static final class State extends Surface { final ItemStackRenderState mold=new ItemStackRenderState(); float fill, fall; }
    static final class ChannelState extends Surface { int edges;boolean flow;float fall; }
    private final ItemModelResolver models;
    private MoldTableClient(BlockEntityRendererProvider.Context c){models=c.itemModelResolver();}
    @Override public State createRenderState(){return new State();}
    @Override public boolean shouldRenderOffScreen(){return true;}
    private static void sprite(Surface state,String texture,int color)
    {
        var sprite=Minecraft.getInstance().getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_BLOCKS,LFC.id(texture)));
        state.u0=sprite.getU(0);state.u1=sprite.getU(1);state.v0=sprite.getV(0);state.v1=sprite.getV(1);state.color=color;
    }
    @Override public void extractRenderState(MoldTable.Data data,State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(data,state,partial,camera,overlay);state.mold.clear();state.fill=0;state.fall=0;
        ItemStack mold=data.items.get(0);if(mold.isEmpty() || data.getLevel()==null)return;
        var id=BuiltInRegistries.ITEM.getKey(mold.getItem());
        ItemStack model=mold.copy();model.set(DataComponents.ITEM_MODEL,net.minecraft.resources.Identifier.fromNamespaceAndPath(id.getNamespace(),"placed_mold/"+id.getPath()));
        models.updateForTopItem(state.mold,model,ItemDisplayContext.FIXED,data.getLevel(),null,0);
        Casting.Charge charge=mold.get(Casting.METAL); String metal="unknown"; boolean solid=false;
        if(!data.items.get(1).isEmpty()) {state.fill=1;solid=true;var melt=Metals.melt(data.items.get(1));if(melt!=null)metal=melt.metal();}
        else if(charge!=null){state.fill=Math.min(1f,(float)charge.amount()/Math.max(1,Casting.moldCapacity(TFCConfig.server(data.getLevel()), mold)));metal=charge.metal(data.getLevel());solid=!charge.molten(data.getLevel(),data.getLevel().getGameTime(),false);}
        if(data.source!=null && !data.route.isEmpty())
        {
            BlockPos parent=data.route.getLast(); state.fall=Math.max(0,parent.getY()-data.getBlockPos().getY());
            if(state.fill==0 && !data.fluid.isEmpty()) metal=data.fluid.startsWith("tfc:metal/")?data.fluid.substring(10):"unknown";
        }
        if(state.fill>0 || state.fall>0)
        {
            String solidTexture=Metals.names().contains(metal)?metal:"copper";
            sprite(state,solid?"block/metal/block/"+solidTexture:"block/molten_still",solid?0xffffffff:PotteryMetalClient.color(metal));
        }
    }
    @Override public void submit(State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera)
    {
        if(!state.mold.isEmpty()){pose.pushPose();pose.translate(.5,.5,.5);state.mold.submit(pose,collector,state.lightCoords,OverlayTexture.NO_OVERLAY,0);pose.popPose();}
        if(state.fill>0) surface(collector,pose,state, .125f,.125f,.875f,.875f,(1+state.fill*.95f)/16f);
        if(state.fall>0) beam(collector,pose,state,state.fall);
    }
    private static void surface(SubmitNodeCollector collector,PoseStack pose,Surface state,float x0,float z0,float x1,float z1,float y)
    {
        final float u0=state.u0,u1=state.u1,v0=state.v0,v1=state.v1; final int color=state.color,light=state.lightCoords;
        collector.submitCustomGeometry(pose,RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS),(matrix,out)->{
            vertex(out,matrix,x0,y,z0,u0,v0,color,light);vertex(out,matrix,x0,y,z1,u0,v1,color,light);
            vertex(out,matrix,x1,y,z1,u1,v1,color,light);vertex(out,matrix,x1,y,z0,u1,v0,color,light);
        });
    }
    private static void beam(SubmitNodeCollector collector,PoseStack pose,Surface state,float height)
    {
        final float u0=state.u0,u1=state.u1,v0=state.v0,v1=state.v1; final int color=state.color,light=state.lightCoords;
        collector.submitCustomGeometry(pose,RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS),(matrix,out)->{
            beamFace(out,matrix,.375f,.375f,.625f,.375f,height,u0,u1,v0,v1,color,light,0,-1);
            beamFace(out,matrix,.625f,.625f,.375f,.625f,height,u0,u1,v0,v1,color,light,0,1);
            beamFace(out,matrix,.375f,.625f,.375f,.375f,height,u0,u1,v0,v1,color,light,-1,0);
            beamFace(out,matrix,.625f,.375f,.625f,.625f,height,u0,u1,v0,v1,color,light,1,0);
        });
    }
    private static void beamFace(VertexConsumer out,PoseStack.Pose pose,float x0,float z0,float x1,float z1,float top,float u0,float u1,float v0,float v1,int color,int light,float nx,float nz)
    {
        beamVertex(out,pose,x0,.25f,z0,u0,v1,color,light,nx,nz);beamVertex(out,pose,x1,.25f,z1,u1,v1,color,light,nx,nz);
        beamVertex(out,pose,x1,top,z1,u1,v0,color,light,nx,nz);beamVertex(out,pose,x0,top,z0,u0,v0,color,light,nx,nz);
    }
    private static void beamVertex(VertexConsumer out,PoseStack.Pose pose,float x,float y,float z,float u,float v,int color,int light,float nx,float nz)
    {out.addVertex(pose,x,y,z).setColor(color).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,nx,0,nz);}
    private static void vertex(VertexConsumer out,PoseStack.Pose matrix,float x,float y,float z,float u,float v,int color,int light)
    {out.addVertex(matrix,x,y,z).setColor(color).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix,0,1,0);}
    private static final class ChannelRenderer implements BlockEntityRenderer<CastingChannel.Data,ChannelState>
    {
        ChannelRenderer(BlockEntityRendererProvider.Context c){}
        @Override public ChannelState createRenderState(){return new ChannelState();}
        @Override public boolean shouldRenderOffScreen(){return true;}
        @Override public void extractRenderState(CastingChannel.Data data,ChannelState state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay)
        {
            BlockEntityRenderer.super.extractRenderState(data,state,partial,camera,overlay);state.flow=data.hasFlow();state.edges=0;state.fall=0;if(!state.flow||data.getLevel()==null)return;
            state.fall=Math.max(0,data.parent.getY()-data.getBlockPos().getY());
            String metal=data.fluid.startsWith("tfc:metal/")?data.fluid.substring(10):"unknown";sprite(state,"block/molten_still",PotteryMetalClient.color(metal));
            for(Direction d:Direction.Plane.HORIZONTAL)
            {
                BlockPos p=data.getBlockPos().relative(d); var other=data.getLevel().getBlockEntity(p);
                if(p.equals(data.parent) || other instanceof CastingChannel.Data next && data.getBlockPos().equals(next.parent) && next.hasFlow()
                    || other instanceof MoldTable.Data table && table.source!=null && !table.route.isEmpty() && table.route.getLast().equals(data.getBlockPos())) state.edges|=1<<d.get2DDataValue();
            }
        }
        @Override public void submit(ChannelState state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera)
        {
            if(!state.flow)return;surface(collector,pose,state,.375f,.375f,.625f,.625f,.251f);
            if(state.fall>0)beam(collector,pose,state,state.fall);
            if((state.edges&(1<<Direction.NORTH.get2DDataValue()))!=0)surface(collector,pose,state,.375f,0,.625f,.375f,.251f);
            if((state.edges&(1<<Direction.SOUTH.get2DDataValue()))!=0)surface(collector,pose,state,.375f,.625f,.625f,1,.251f);
            if((state.edges&(1<<Direction.WEST.get2DDataValue()))!=0)surface(collector,pose,state,0,.375f,.375f,.625f,.251f);
            if((state.edges&(1<<Direction.EAST.get2DDataValue()))!=0)surface(collector,pose,state,.625f,.375f,1,.625f,.251f);
        }
    }
}

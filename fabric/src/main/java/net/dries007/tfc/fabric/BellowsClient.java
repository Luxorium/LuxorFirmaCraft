/* Licensed under the EUPL, Version 1.2. Bellows mesh adapted from TFC BellowsBlockEntityRenderer. */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

final class BellowsClient implements BlockEntityRenderer<Bellows.Data, BellowsClient.State>
{
    private static final Identifier SIDE=LFC.id("textures/block/devices/bellows/side.png"), BACK=LFC.id("textures/block/devices/bellows/back.png");
    static void register()
    {
        BlockEntityRendererProvider<Bellows.Data, State> renderer = BellowsClient::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("bellows"), renderer);
    }
    static final class State extends BlockEntityRenderState { Direction facing; float extension; }
    private BellowsClient(BlockEntityRendererProvider.Context context) {}
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(Bellows.Data data, State state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(data,state,partial,camera,overlay);
        state.facing=data.getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
        state.extension=data.extension(partial);
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
    {
        float width=1-state.extension;
        int light=state.lightCoords;
        Direction facing=state.facing;
        pose.pushPose(); pose.translate(.5,0,.5); pose.rotateDegrees(Axis.YP,180-90*facing.get2DDataValue()); pose.translate(-.5,0,-.5);
        collector.submitCustomGeometry(pose,RenderTypes.entityCutout(SIDE),(p,b)-> {
            float last=.125f, step=(width-.125f)/4f, change=.0125f*(1.8f/width);
            Direction side=facing.getClockWise();
            float sideShade=side.getStepX()!=0?.6f:.8f;
            for (int i=0;i<4;i++)
            {
                float next=last+step; boolean indent=i%2==0;
                float min=indent?.125f+change:.125f, max=indent?.875f-change:.875f;
                float d=indent?-change:change;
                float[][] v=vertices(min,max,next,max,min,last,d,d);
                float[][] normal={{-1,0,0},{1,0,0},{0,-1,0},{0,1,0}};
                for (int q=0;q<4;q++) for (int j=0;j<4;j++)
                {
                    float[] x=v[q*4+j], n=normal[q];
                    MechanicalGeometry.vertex(p,b,light,x[0],x[1],x[2],(i+1-x[3])*.25f,x[4],n[0],n[1],n[2],q<2?sideShade:q==2?.5f:1f);
                }
                last=next;
            }
        });
        collector.submitCustomGeometry(pose,RenderTypes.entityCutout(BACK),(p,b)->MechanicalGeometry.cuboid(p,b,light,0,0,width,1,1,width+.125f,true));
        pose.popPose();
    }
    private static float[][] vertices(float minX,float minY,float minZ,float maxX,float maxY,float maxZ,float dx,float dy)
    {
        return new float[][] {
            {minX,minY,minZ,0,1},{minX+dx,minY-dy,maxZ,1,1},{minX+dx,maxY+dy,maxZ,1,0},{minX,maxY,minZ,0,0},
            {maxX-dx,minY-dy,maxZ,1,0},{maxX,minY,minZ,0,0},{maxX,maxY,minZ,0,1},{maxX-dx,maxY+dy,maxZ,1,1},
            {minX,maxY,minZ,0,1},{minX+dx,maxY+dy,maxZ,1,1},{maxX-dx,maxY+dy,maxZ,1,0},{maxX,maxY,minZ,0,0},
            {minX+dx,minY-dy,maxZ,1,0},{minX,minY,minZ,0,0},{maxX,minY,minZ,0,1},{maxX-dx,minY-dy,maxZ,1,1}
        };
    }
}

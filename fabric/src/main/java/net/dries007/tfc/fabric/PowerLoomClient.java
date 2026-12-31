/* Licensed under the EUPL, Version 1.2. Geometry adapted from TFC PowerLoomBlockEntityRenderer. */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

final class PowerLoomClient implements BlockEntityRenderer<PowerLoom.Data,PowerLoomClient.State>
{
    private static final Identifier STEEL=LFC.id("textures/block/metal/block/steel.png"), BAR=LFC.id("textures/block/devices/power_loom/bar.png");
    static final class State extends BlockEntityRenderState
    { Direction facing; float angle; int count,max,progress,steps; Identifier fabric; }
    PowerLoomClient(BlockEntityRendererProvider.Context context) {}
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(PowerLoom.Data data,State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(data,state,partial,camera,overlay);
        state.facing=data.getBlockState().getValue(PowerLoom.FACING); state.angle=data.visualAngle(partial);
        state.count=data.visualCount(); state.max=data.visualMaxPieces(); state.steps=data.visualSteps(); state.progress=data.visualProgress();
        Identifier raw=data.visualTexture()==null?null:Identifier.tryParse(data.visualTexture());
        state.fabric=raw==null?null:Identifier.fromNamespaceAndPath(raw.getNamespace(),"textures/"+raw.getPath()+".png");
    }
    @Override public void submit(State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera)
    {
        final int light=state.lightCoords;
        pose.pushPose(); pose.translate(.5,.5,.5);
        Direction.Axis axis=state.facing.getCounterClockWise().getAxis();
        if (axis==Direction.Axis.X) pose.rotateDegrees(Axis.YP,90);
        else if (axis==Direction.Axis.Y) pose.rotateDegrees(Axis.XN,90);
        pose.rotateDegrees(Axis.ZP,(float)Math.toDegrees(-state.angle)); pose.translate(-.5,-.5,-.5);
        collector.submitCustomGeometry(pose,RenderTypes.entityCutout(STEEL),(p,b)->MechanicalGeometry.cuboid(p,b,light,7f/16,7f/16,1f/16,9f/16,9f/16,15f/16,false));
        pose.popPose();
        float sin=Mth.sin(state.angle*16f), base=10.25f/16, center=base+2f/16;
        boolean weaving=state.max>0 && state.count>0;
        pose.pushPose(); pose.translate(.5,0,.5); pose.rotateDegrees(Axis.YP,180-90*state.facing.get2DDataValue()); pose.translate(-.5,0,-.5);
        if (state.fabric!=null)
        {
            Identifier texture=state.fabric;
            int count=state.count,max=state.max,steps=state.steps,progress=state.progress;
            collector.submitCustomGeometry(pose,RenderTypes.entityCutout(texture),(p,b)-> {
                if (max<=0 || count<=0) { strip(p,b,light,2f/16,14f/16,base,0,base,1,12f/16,0); return; }
                float width=12f/16/max, peak=Math.abs(sin)*3f/16;
                int done=steps>0?(int)((float)progress/steps*count):0;
                for (int i=0;i<Math.min(count,max);i++)
                {
                    float x1=2f/16+i*width,x2=x1+width;
                    float v1=i<done?(float)(max-i)/max*12f/16:width;
                    float v2=i<done?(float)(max-i-1)/max*12f/16:0;
                    boolean raised=(i%2==0)==(sin>0); float apex=(i%2==0?6f:8f)/16;
                    if (raised && peak>0)
                    {
                        strip(p,b,light,x1,x2,base,0,base,apex-4f/16,v1,v2);
                        strip(p,b,light,x1,x2,base,apex-4f/16,base+peak,apex,v1,v2);
                        strip(p,b,light,x1,x2,base+peak,apex,base,apex+4f/16,v1,v2);
                        strip(p,b,light,x1,x2,base,apex+4f/16,base,1,v1,v2);
                    }
                    else strip(p,b,light,x1,x2,base,0,base,1,v1,v2);
                }
            });
        }
        float bar1=weaving?center+sin*1.5f/16:center, bar2=weaving?center-sin*1.5f/16:center;
        float shuttle=weaving?11f/16+Mth.sin(2*state.angle*16)/16:11f/16;
        float weft=8f/16-Mth.cos(state.angle*16)*6f/16;
        collector.submitCustomGeometry(pose,RenderTypes.entityCutout(BAR),(p,b)-> {
            MechanicalGeometry.cuboid(p,b,light,1f/16,bar1-1f/16,5.5f/16,15f/16,bar1+1f/16,6.5f/16,true);
            MechanicalGeometry.cuboid(p,b,light,1f/16,bar2-1f/16,7.5f/16,15f/16,bar2+1f/16,8.5f/16,true);
            MechanicalGeometry.cuboid(p,b,light,0,base+1f/16,shuttle-.5f/16,1,base+3f/16,shuttle+.5f/16,true);
            if (weaving) MechanicalGeometry.cuboid(p,b,light,weft-1f/16,base,9.5f/16,weft+1f/16,base+1f/16,10.5f/16,true);
        });
        pose.popPose();
    }
    private static void strip(PoseStack.Pose p,com.mojang.blaze3d.vertex.VertexConsumer b,int light,float x1,float x2,float yf,float zf,float yb,float zb,float v1,float v2)
    {
        MechanicalGeometry.vertex(p,b,light,x1,yf,zf,zf,v1,0,1,0,1); MechanicalGeometry.vertex(p,b,light,x1,yb,zb,zb,v1,0,1,0,1);
        MechanicalGeometry.vertex(p,b,light,x2,yb,zb,zb,v2,0,1,0,1); MechanicalGeometry.vertex(p,b,light,x2,yf,zf,zf,v2,0,1,0,1);
        MechanicalGeometry.vertex(p,b,light,x1,yb,zb,zb,v1,0,-1,0,.5f); MechanicalGeometry.vertex(p,b,light,x1,yf,zf,zf,v1,0,-1,0,.5f);
        MechanicalGeometry.vertex(p,b,light,x2,yf,zf,zf,v2,0,-1,0,.5f); MechanicalGeometry.vertex(p,b,light,x2,yb,zb,zb,v2,0,-1,0,.5f);
    }
}

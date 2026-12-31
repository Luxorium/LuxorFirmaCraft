/* Licensed under the EUPL, Version 1.2. */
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

final class TripHammerClient implements BlockEntityRenderer<TripHammer.Data,TripHammerClient.State>
{
    private static final Identifier WOOD=LFC.id("textures/block/wood/planks/oak.png");
    static void register()
    {
        BlockEntityRendererProvider<TripHammer.Data,State> provider=TripHammerClient::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,LFC.id("trip_hammer"),provider);
    }
    private TripHammerClient(BlockEntityRendererProvider.Context context) {}
    static final class State extends BlockEntityRenderState { Direction facing,rotationDirection; float angle,speed; boolean connected; Identifier texture; }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(TripHammer.Data data,State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(data,state,partial,camera,overlay);
        state.facing=data.getBlockState().getValue(TripHammer.FACING); state.connected=data.visualConnected();
        state.rotationDirection=data.visualDirection(); state.speed=data.visualSpeed(); state.angle=data.visualAngle(partial)*Mth.RAD_TO_DEG;
        state.texture=null;
        if (!data.hammer().isEmpty())
        {
            Identifier item=BuiltInRegistries.ITEM.getKey(data.hammer().getItem());
            if (item.getNamespace().equals("tfc") && item.getPath().startsWith("metal/hammer/")) state.texture=LFC.id("textures/block/metal/smooth/"+item.getPath().substring("metal/hammer/".length())+".png");
        }
    }
    @Override public void submit(State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera)
    {
        if (state.texture==null) return;
        float angle=state.angle, pivot=0;
        if (state.connected && state.rotationDirection==state.facing.getClockWise())
        {
            if (state.speed<0) { if (angle>180 && angle<230) pivot=45-(angle-180)*45/50; else if (angle>177 && angle<180) pivot=(angle-177)*45/3; }
            else { if (angle>130 && angle<180) pivot=(angle-130)*45/50; else if (angle>180 && angle<183) pivot=45-(angle-180)*45/3; }
        }
        final int light=state.lightCoords; final Identifier texture=state.texture;
        pose.pushPose(); pose.translate(.5,.5,.5); pose.rotateDegrees(Axis.YP,180-90*state.facing.get2DDataValue()); pose.translate(-.5,-.5,-.5);
        if (pivot!=0) { pose.translate(.5,14/16f,3/16f); pose.rotateDegrees(Axis.XP,pivot); pose.translate(-.5,-14/16f,-3/16f); }
        collector.submitCustomGeometry(pose,RenderTypes.entityCutout(WOOD),(p,b)->MechanicalGeometry.cuboid(p,b,light,6.5f/16,12.5f/16,-6f/16,9.5f/16,15.5f/16,10f/16,false));
        collector.submitCustomGeometry(pose,RenderTypes.entityCutout(texture),(p,b)->MechanicalGeometry.cuboid(p,b,light,5.5f/16,11f/16,-11f/16,10.5f/16,17f/16,-6f/16,false));
        pose.popPose();
    }
}

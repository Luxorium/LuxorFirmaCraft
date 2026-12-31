/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.SimpleUnbakedExtraModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

final class MechanicalCrankClient implements BlockEntityRenderer<HeatingCrankshaft.Data, MechanicalCrankClient.State>
{
    private static final Identifier STEEL = LFC.id("textures/block/metal/block/steel.png");
    private static final Identifier BRASS = LFC.id("textures/block/metal/smooth/brass.png");
    private static final ExtraModelKey<BlockStateModel> SOURCE_WHEEL = ExtraModelKey.create(() -> "tfc crankshaft wheel");
    static void register()
    {
        ModelLoadingPlugin.register(context -> context.addModel(SOURCE_WHEEL, SimpleUnbakedExtraModel.blockStateModel(LFC.id("block/crankshaft_wheel"))));
        BlockEntityRendererProvider<HeatingCrankshaft.Data, State> provider = MechanicalCrankClient::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("crankshaft"), provider);
    }
    static final class State extends BlockEntityRenderState { Direction facing; boolean shaft,pump; float angle; final java.util.List<BlockStateModelPart> wheelParts = new java.util.ArrayList<>(); }
    private MechanicalCrankClient(BlockEntityRendererProvider.Context context) {}
    @Override public State createRenderState() { return new State(); }
    @Override public boolean shouldRenderOffScreen() { return true; }
    @Override public void extractRenderState(HeatingCrankshaft.Data data, State state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(data,state,partial,camera,overlay);
        state.facing=data.getBlockState().getValue(HeatingCrankshaft.FACING);
        state.shaft=data.getBlockState().getValue(HeatingCrankshaft.PART)==HeatingCrankshaft.Part.SHAFT;
        state.pump=false;
        if (state.shaft && data.getLevel()!=null)
        {
            var next=data.getBlockPos().relative(state.facing);
            if (data.getLevel().hasChunkAt(next))
            {
                var block=data.getLevel().getBlockState(next);
                state.pump=block.getBlock() instanceof SteelPump && block.getValue(SteelPump.FACING)==state.facing;
            }
        }
        state.wheelParts.clear();
        if (!state.shaft) Minecraft.getInstance().getModelManager().getModel(SOURCE_WHEEL).collectParts(net.minecraft.util.RandomSource.create(42), state.wheelParts);
        if (state.shaft && data.getLevel()!=null && data.getLevel().getBlockEntity(data.getBlockPos().relative(state.facing.getOpposite())) instanceof HeatingCrankshaft.Data base) data=base;
        float angle=data.visualAngle(partial);
        if (state.facing==Direction.NORTH || state.facing==Direction.EAST) angle=Mth.TWO_PI-angle;
        state.angle=(angle+Mth.PI)%Mth.TWO_PI;
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
    {
        pose.pushPose(); pose.translate(.5,.5,.5); pose.rotateDegrees(Axis.YP,180-90*state.facing.get2DDataValue());
        if (!state.shaft)
        {
            pose.rotateDegrees(Axis.XP,(float)Math.toDegrees(state.angle+Mth.PI)); pose.translate(-.5,-.5,-.5);
            collector.submitBlockModel(pose,RenderTypes.cutoutMovingBlock(),state.wheelParts,net.minecraft.client.renderer.block.BlockModelRenderState.EMPTY_TINTS,state.lightCoords,OverlayTexture.NO_OVERLAY,0);
        }
        else
        {
            final int light=state.lightCoords;
            int q=Math.clamp((int)(state.angle/Mth.HALF_PI),0,3);
            float unit=q==0||q==3?state.angle:q==1?Mth.PI-state.angle:state.angle-Mth.PI;
            float cb=.25f*Mth.sin(unit), oc=.25f*Mth.cos(unit), ch=Mth.sqrt(.75f*.75f-cb*cb);
            float length=1.5f-ch+(q==1||q==2?oc:-oc), raise=(float)Math.acos(ch/.75f)*(q==2||q==3?1:-1);
            pose.translate(1/16f,0,length-.5f);
            collector.submitCustomGeometry(pose,RenderTypes.entityCutout(STEEL),(p,b)->MechanicalGeometry.cuboid(p,b,light,-2/16f,-2/16f,-2/16f,2/16f,2/16f,2/16f,true));
            collector.submitCustomGeometry(pose,RenderTypes.entityCutout(STEEL),(p,b)->MechanicalGeometry.cuboid(p,b,light,-1/16f,-1/16f,-1.03125f,1/16f,1/16f,1/16f,true));
            if (state.pump) collector.submitCustomGeometry(pose,RenderTypes.entityCutout(BRASS),(p,b)->MechanicalGeometry.cuboid(p,b,light,-2/16f,-2/16f,-1.125f,2/16f,2/16f,-.875f,true));
            pose.rotateDegrees(Axis.XP,(float)Math.toDegrees(raise));
            collector.submitCustomGeometry(pose,RenderTypes.entityCutout(STEEL),(p,b)->MechanicalGeometry.cuboid(p,b,light,-1/16f,-1/16f,-1/16f,1/16f,1/16f,13/16f,true));
        }
        pose.popPose();
    }
}

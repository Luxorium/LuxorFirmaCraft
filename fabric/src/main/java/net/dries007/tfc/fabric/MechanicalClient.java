/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.geom.ModelLayerLocation;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** In-world mechanical renderers; the wheel geometry is shared with the field guide. */
final class MechanicalClient
{
    private static final ModelLayerLocation WHEEL = new ModelLayerLocation(LFC.id("mechanical_water_wheel"), "main");
    private static final ModelLayerLocation CLOTH = new ModelLayerLocation(LFC.id("mechanical_blade_cloth"), "main");
    private static final ModelLayerLocation LATTICE = new ModelLayerLocation(LFC.id("mechanical_blade_lattice"), "main");
    private static final ModelLayerLocation RUSTIC = new ModelLayerLocation(LFC.id("mechanical_blade_rustic"), "main");
    static void register()
    {
        ModelLayerRegistry.registerModelLayer(WHEEL, FieldGuideWheelModel::createBodyLayer);
        BlockEntityRendererProvider<Mechanical.Data, WheelState> renderer = Wheel::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("water_wheel"), renderer);
        ModelLayerRegistry.registerModelLayer(CLOTH, MechanicalBladeModels::cloth);
        ModelLayerRegistry.registerModelLayer(LATTICE, MechanicalBladeModels::lattice);
        ModelLayerRegistry.registerModelLayer(RUSTIC, MechanicalBladeModels::rustic);
        BlockEntityRendererProvider<MechanicalWindmill.Data, WindState> windmill = Windmill::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("windmill"), windmill);
        BlockEntityRendererProvider<Mechanical.Data, ShaftState> shaft = Shaft::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("axle"), shaft);
        // MappedRegistry requires a distinct provider value for each renderer ID.
        BlockEntityRendererProvider<Mechanical.Data, ShaftState> bladedShaft = Shaft::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("bladed_axle"), bladedShaft);
    }
    private static final class WindState extends BlockEntityRenderState
    {
        final Identifier[] blades = new Identifier[5];
        Direction.Axis axis;
        float angle;
        int count;
        Identifier woodTexture;
    }
    private static final class Windmill implements BlockEntityRenderer<MechanicalWindmill.Data, WindState>
    {
        private static final int[] DYE = {0xf9fffe,0xf9801d,0xc74ebd,0x3ab3da,0xfed83d,0x80c71f,0xf38baa,0x474f52,0x9d9d97,0x169c9c,0x8932b8,0x3c44aa,0x835432,0x5e7c16,0xb02e26,0x1d1d21};
        private final MechanicalBladeModels.Blade[] models;
        Windmill(BlockEntityRendererProvider.Context context) { models = new MechanicalBladeModels.Blade[] { new MechanicalBladeModels.Blade(context.bakeLayer(CLOTH)), new MechanicalBladeModels.Blade(context.bakeLayer(LATTICE)), new MechanicalBladeModels.Blade(context.bakeLayer(RUSTIC)) }; }
        @Override public WindState createRenderState() { return new WindState(); }
        @Override public boolean shouldRenderOffScreen() { return true; }
        @Override public void extractRenderState(MechanicalWindmill.Data data, WindState state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
        {
            BlockEntityRenderer.super.extractRenderState(data, state, partial, camera, overlay);
            state.axis = data.getBlockState().getValue(MechanicalWindmill.AXIS);
            state.angle = data.visualAngle(partial); state.count = 0;
            state.woodTexture = woodTexture(data.getBlockState().getBlock());
            java.util.Arrays.fill(state.blades, null);
            for (int i = 0; i < 5; i++) if (!data.blade(i).isEmpty()) state.blades[state.count++] = BuiltInRegistries.ITEM.getKey(data.blade(i).getItem());
        }
        @Override public void submit(WindState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
        {
            if (state.count == 0) return;
            drawShaft(false, state.woodTexture, state.axis, state.angle, pose, collector, state.lightCoords);
            pose.pushPose();
            boolean axisX = state.axis == Direction.Axis.X;
            if (!axisX) pose.rotateDegrees(Axis.YN, 90);
            pose.rotateDegrees(Axis.XN, 90);
            pose.translate(.5f, axisX ? -2 : -1, .5f);
            boolean fullRustic = state.count == 5;
            for (Identifier blade : state.blades) if (blade == null || !blade.getPath().equals("rustic_windmill_blade")) fullRustic = false;
            for (int i=0; i<state.count; i++)
            {
                Identifier blade = state.blades[i];
                if (blade == null || !blade.getNamespace().equals("tfc")) continue;
                String path = blade.getPath();
                int type = path.equals("lattice_windmill_blade") ? 1 : path.equals("rustic_windmill_blade") ? 2 : path.startsWith("windmill_blade/") ? 0 : -1;
                if (type < 0) continue;
                int tint = -1;
                if (type == 0) { var color = net.minecraft.world.item.DyeColor.byName(path.substring(path.lastIndexOf('/') + 1), net.minecraft.world.item.DyeColor.WHITE); if (color != net.minecraft.world.item.DyeColor.WHITE) tint = 0xff000000 | DYE[color.getId()]; }
                Identifier texture = LFC.id("textures/entity/misc/windmill_blade" + (type == 1 ? "_lattice" : type == 2 ? "_rustic" : "") + ".png");
                float angle = state.angle + (float) (2 * Math.PI * i / state.count);
                pose.pushPose(); pose.translate(.0001f*i,.0001f*i,.0001f*i);
                var model = models[type]; var layer = RenderTypes.entityCutout(texture);
                collector.submitModel(model, new MechanicalBladeModels.Pose(angle, false, false), pose, layer, state.lightCoords, OverlayTexture.NO_OVERLAY, -1, null, 0);
                collector.submitModel(model, new MechanicalBladeModels.Pose(angle, true, false), pose, layer, state.lightCoords, OverlayTexture.NO_OVERLAY, tint, null, 0);
                if (fullRustic) collector.submitModel(model, new MechanicalBladeModels.Pose(angle, false, true), pose, layer, state.lightCoords, OverlayTexture.NO_OVERLAY, -1, null, 0);
                pose.popPose();
            }
            pose.popPose();
        }
    }
    private static Identifier woodTexture(net.minecraft.world.level.block.Block block)
    {
        String path = BuiltInRegistries.BLOCK.getKey(block).getPath();
        return LFC.id("textures/block/wood/planks/" + path.substring(path.lastIndexOf('/') + 1) + ".png");
    }
    private static void drawShaft(boolean cutter, Identifier texture, Direction.Axis axis, float angle, PoseStack pose, SubmitNodeCollector collector, int light)
    {
        pose.pushPose(); pose.translate(.5,.5,.5);
        if (axis == Direction.Axis.X) pose.rotateDegrees(Axis.YP, 90);
        else if (axis == Direction.Axis.Y) pose.rotateDegrees(Axis.XN, 90);
        pose.rotateDegrees(Axis.ZP, (float) Math.toDegrees(-angle));
        collector.submitCustomGeometry(pose, RenderTypes.entityCutout(texture), (p,b) -> {
            if (cutter) MechanicalGeometry.cuboid(p,b,light,-1/16f,2/16f,-2/16f,1/16f,9.5f/16f,2/16f,false);
            else MechanicalGeometry.cuboid(p,b,light,-2/16f,-2/16f,-.5f,2/16f,2/16f,.5f,false);
        });
        pose.popPose();
    }
    private static final class ShaftState extends BlockEntityRenderState
    {
        Identifier texture; Direction.Axis axis; float angle; boolean bladed;
    }
    private static final class Shaft implements BlockEntityRenderer<Mechanical.Data, ShaftState>
    {
        Shaft(BlockEntityRendererProvider.Context context) {}
        @Override public ShaftState createRenderState() { return new ShaftState(); }
        @Override public void extractRenderState(Mechanical.Data data, ShaftState state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
        {
            BlockEntityRenderer.super.extractRenderState(data, state, partial, camera, overlay);
            state.axis = data.getBlockState().getValue(MechanicalAxle.AXIS);
            state.texture = woodTexture(data.getBlockState().getBlock()); state.angle = data.visualAngle(partial);
            state.bladed = ((MechanicalAxle) data.getBlockState().getBlock()).kind == Mechanical.Kind.BLADED;
        }
        @Override public void submit(ShaftState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
        {
            drawShaft(false, state.texture, state.axis, state.angle, pose, collector, state.lightCoords);
            if (state.bladed) drawShaft(true, LFC.id("textures/block/metal/block/steel.png"), state.axis, state.angle, pose, collector, state.lightCoords);
        }
    }
    private static final class WheelState extends BlockEntityRenderState
    {
        float angle;
        Direction.Axis axis = Direction.Axis.X;
        Identifier texture;
    }
    private static final class Wheel implements BlockEntityRenderer<Mechanical.Data, WheelState>
    {
        private final FieldGuideWheelModel model;
        Wheel(BlockEntityRendererProvider.Context context) { model = new FieldGuideWheelModel(context.bakeLayer(WHEEL)); }
        @Override public WheelState createRenderState() { return new WheelState(); }
        @Override public boolean shouldRenderOffScreen() { return true; }
        @Override public void extractRenderState(Mechanical.Data data, WheelState state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
        {
            BlockEntityRenderer.super.extractRenderState(data, state, partial, camera, overlay);
            state.angle = data.visualAngle(partial);
            state.axis = data.getBlockState().getValue(MechanicalWheel.AXIS);
            String path = BuiltInRegistries.BLOCK.getKey(data.getBlockState().getBlock()).getPath();
            String wood = path.substring(path.lastIndexOf('/') + 1);
            state.texture = LFC.id("textures/entity/water_wheel/" + wood + ".png");
        }
        @Override public void submit(WheelState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
        {
            if (state.texture == null) return;
            pose.pushPose();
            pose.translate(.5f, -.5f, .5f);
            if (state.axis == Direction.Axis.Z) pose.rotateDegrees(Axis.YN, 90);
            collector.submitModel(model, state.angle, pose, RenderTypes.entityCutout(state.texture), state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
    }
    private MechanicalClient() {}
}

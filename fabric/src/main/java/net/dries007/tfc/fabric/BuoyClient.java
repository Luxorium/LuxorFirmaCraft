/* Licensed under the EUPL, Version 1.2. Animation adapted from TFC BuoyBlockEntityRenderer. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

final class BuoyClient implements BlockEntityRenderer<BuoyData, BuoyClient.State>
{
    private static final Identifier ROPE = LFC.id("textures/block/burlap.png");
    private static final float PIVOT_Y = 3 / 16f, SINK_DEPTH = 5 / 16f, ROPE_MIN = 7.5f / 16f, ROPE_MAX = 8.5f / 16f;

    static void register()
    {
        final BlockEntityRendererProvider<BuoyData, State> provider = BuoyClient::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("buoy"), provider);
    }

    static final class State extends BlockEntityRenderState
    {
        final List<BlockStateModelPart> parts = new ArrayList<>();
        double time;
        float windX, windZ, strength;
        int[] ropeLight = new int[0];
    }

    private BuoyClient(BlockEntityRendererProvider.Context context) {}

    @Override public State createRenderState() { return new State(); }

    @Override public boolean shouldRenderOffScreen() { return true; }

    @Override
    public void extractRenderState(BuoyData buoy, State state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(buoy, state, partial, camera, overlay);
        final BlockPos pos = buoy.getBlockPos();
        state.parts.clear();
        Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(buoy.getBlockState()).collectParts(RandomSource.create(42), state.parts);
        state.time = buoy.phase(partial) + (HashCommon.mix(pos.asLong()) & 0xFFFF); // seed by position
        state.windX = buoy.windX();
        state.windZ = buoy.windZ();
        state.strength = buoy.windStrength();
        state.ropeLight = new int[buoy.getLevel() != null && buoy.connected() ? buoy.ropes : 0];
        for (int i = 0; i < state.ropeLight.length; i++) state.ropeLight[i] = LightCoordsUtil.getLightCoords(buoy.getLevel(), pos.below(i + 1));
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
    {
        for (int depth = 1; depth <= state.ropeLight.length; depth++)
        {
            final float top = Math.min(1 - depth, -SINK_DEPTH), bottom = -depth;
            final int light = state.ropeLight[depth - 1];
            collector.submitCustomGeometry(pose, RenderTypes.entityCutout(ROPE), (p, b) -> {
                MechanicalGeometry.quads(p, b, light, MechanicalGeometry.getXVertices(ROPE_MIN, bottom, ROPE_MIN, ROPE_MAX, top, ROPE_MAX), ROPE_MAX - ROPE_MIN, top - bottom, 1, 0, 0, true);
                MechanicalGeometry.quads(p, b, light, MechanicalGeometry.getZVertices(ROPE_MIN, bottom, ROPE_MIN, ROPE_MAX, top, ROPE_MAX), ROPE_MAX - ROPE_MIN, top - bottom, 0, 0, 1, true);
            });
        }

        pose.pushPose();
        pose.translate(0.5f, PIVOT_Y - SINK_DEPTH, 0.5f);
        final float rock = 6f * (1 + state.strength * 1.5f);
        pose.translate(0, Math.sin(state.time * 0.06f) / 32f * (1 + state.strength), 0);

        // Lean downwind, by rotating around the horizontal axis perpendicular to the wind
        final float length = Mth.sqrt(state.windX * state.windX + state.windZ * state.windZ);
        if (length > 1e-4f)
        {
            pose.rotate(new Quaternionf().rotationAxis(state.strength * 15f * Mth.DEG_TO_RAD, state.windZ / length, 0, -state.windX / length));
        }
        pose.rotateDegrees(Axis.XP, (float) Math.sin(state.time * 0.045f) * rock);
        pose.rotateDegrees(Axis.ZP, (float) Math.cos(state.time * 0.045f * 0.7f) * rock);
        pose.rotateDegrees(Axis.YP, (float) ((state.time * 0.4f) % 360));
        pose.translate(-0.5f, -PIVOT_Y, -0.5f);
        collector.submitBlockModel(pose, RenderTypes.cutoutMovingBlock(), state.parts, BlockModelRenderState.EMPTY_TINTS, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }
}

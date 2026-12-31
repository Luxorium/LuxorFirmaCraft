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
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Registry;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

/** Renders the five independent items at the original TFC grill positions. */
final class FirepitGrillRenderer implements BlockEntityRenderer<FirepitGrillData, FirepitGrillRenderer.State>
{
    static void register()
    {
        BlockEntityRendererProvider<FirepitGrillData, State> renderer = FirepitGrillRenderer::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("grill"), renderer);
    }
    static final class State extends BlockEntityRenderState
    {
        final ItemStackRenderState[] items = {new ItemStackRenderState(), new ItemStackRenderState(), new ItemStackRenderState(), new ItemStackRenderState(), new ItemStackRenderState()};
    }
    private static final double[][] CENTERS = {{.3,.3},{.3,.7},{.7,.3},{.7,.7},{.5,.5}};
    private final ItemModelResolver models;
    FirepitGrillRenderer(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(FirepitGrillData data, State state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(data, state, partial, camera, overlay);
        for (int i = 0; i < 5; i++)
        {
            state.items[i].clear();
            var item = data.inventory.getItem(i + 4);
            if (!item.isEmpty()) models.updateForTopItem(state.items[i], item, ItemDisplayContext.FIXED, data.getLevel(), null, i);
        }
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
    {
        for (int i = 0; i < 5; i++)
        {
            if (state.items[i].isEmpty()) continue;
            pose.pushPose(); pose.translate(CENTERS[i][0], .628125, CENTERS[i][1]);
            pose.scale(.3f, .3f, .3f); pose.rotateDegrees(Axis.XP, 90f); pose.rotateDegrees(Axis.ZP, 180f);
            state.items[i].submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0); pose.popPose();
        }
    }
}

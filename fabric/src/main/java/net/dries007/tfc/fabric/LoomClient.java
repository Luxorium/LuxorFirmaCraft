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

/** Shows the current material or finished cloth on the loom frame. */
public final class LoomClient
{
    public static void register()
    {
        final BlockEntityRendererProvider<LoomData, State> renderer = Renderer::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("loom"), renderer);
        final BlockEntityRendererProvider<PowerLoom.Data, PowerLoomClient.State> poweredRenderer = PowerLoomClient::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("power_loom"), poweredRenderer);
    }
    private static final class State extends BlockEntityRenderState
    {
        final ItemStackRenderState item = new ItemStackRenderState();
        int direction;
    }
    private static final class Renderer implements BlockEntityRenderer<LoomData, State>
    {
        private final ItemModelResolver models;
        Renderer(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }
        @Override public State createRenderState() { return new State(); }
        @Override public void extractRenderState(LoomData data, State state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
        {
            BlockEntityRenderer.super.extractRenderState(data, state, partial, camera, overlay);
            state.direction = data.getBlockState().getValue(Loom.FACING).get2DDataValue();
            state.item.clear();
            if (!data.displayed().isEmpty()) models.updateForTopItem(state.item, data.displayed(), ItemDisplayContext.FIXED, data.getLevel(), null, 0);
        }
        @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
        {
            if (state.item.isEmpty()) return;
            final float[] angle = {180, 90, 0, 270};
            pose.pushPose(); pose.translate(.5, .55, .5); pose.rotateDegrees(Axis.YP, angle[state.direction]);
            pose.scale(.65f, .65f, .65f);
            state.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0); pose.popPose();
        }
    }
}

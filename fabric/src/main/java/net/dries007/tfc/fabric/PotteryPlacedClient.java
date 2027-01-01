/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;

final class PotteryPlacedClient implements BlockEntityRenderer<PotteryPlacedItem.Data, PotteryClient.State>
{
    @Override public int getViewDistance() { return 24; }
    private final ItemModelResolver models;
    PotteryPlacedClient(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }
    @Override public PotteryClient.State createRenderState() { return new PotteryClient.State(); }
    @Override public void extractRenderState(PotteryPlacedItem.Data item, PotteryClient.State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(item, state, partialTick, camera, overlay);
        System.arraycopy(item.rotations, 0, state.rotations, 0, state.rotations.length);
        PotteryClient.extractItems(models, item, state, item::displayed, item.large);
    }
    @Override public void submit(PotteryClient.State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
    {
        PotteryClient.submitItems(state, pose, collector);
    }
}

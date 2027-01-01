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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

final class AnvilRenderer implements BlockEntityRenderer<AnvilData, AnvilRenderer.State>
{
    private final ItemModelResolver models;
    static void register()
    {
        BlockEntityRendererProvider<AnvilData, State> provider = AnvilRenderer::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("anvil"), provider);
    }
    private AnvilRenderer(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }
    static final class State extends BlockEntityRenderState
    {
        final int[] glow = new int[4];
        final ItemStackRenderState[] items = {new ItemStackRenderState(), new ItemStackRenderState(), new ItemStackRenderState(), new ItemStackRenderState()};
        float y, angle;
    }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(AnvilData anvil, State state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(anvil, state, partial, camera, overlay);
        state.y = anvil.tier() == 0 ? 0.875f : 0.6875f;
        state.angle = anvil.tier() == 0 ? 270f : anvil.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING).get2DDataValue() * 90f + 270f;
        for (int slot = 0; slot < 4; slot++)
        {
            state.items[slot].clear();
            var stack = anvil.inventory.getItem(slot);
            state.glow[slot] = slot == AnvilData.MAIN || slot == AnvilData.SECOND ? HeatGlow.level(ItemLooksClient.temperature(stack)) : 0;
            if (!stack.isEmpty()) models.updateForTopItem(state.items[slot], stack, ItemDisplayContext.FIXED, anvil.getLevel(), null, slot);
        }
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
    {
        pose.pushPose();
        pose.translate(0.5, state.y + 0.003125, 0.5);
        pose.scale(0.3f, 0.3f, 0.3f);
        pose.rotateDegrees(Axis.XP, 90);
        pose.rotateDegrees(Axis.ZP, state.angle);
        pose.translate(-0.4, 0, 0);
        draw(state, pose, collector, AnvilData.HAMMER);
        pose.translate(1.15, 0, 0);
        draw(state, pose, collector, AnvilData.MAIN);
        pose.translate(0.4, 0, -0.05);
        draw(state, pose, collector, AnvilData.SECOND);
        if (!state.items[AnvilData.FLUX].isEmpty())
        {
            pose.pushPose();
            pose.translate(-0.9, -0.25, 0.05);
            pose.scale(0.6f, 0.6f, 0.6f);
            draw(state, pose, collector, AnvilData.FLUX);
            pose.popPose();
        }
        pose.popPose();
    }
    private static void draw(State state, PoseStack pose, SubmitNodeCollector collector, int slot)
    {
        if (!state.items[slot].isEmpty()) state.items[slot].submit(pose, collector, HeatGlow.light(state.lightCoords, state.glow[slot]), OverlayTexture.NO_OVERLAY, 0);
    }
}

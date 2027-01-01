/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Preview the same transformation that a right click would perform. */
final class InteractionPreview
{
    static void register()
    {
        LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, outline) -> {
            final Minecraft mc = Minecraft.getInstance();
            if (outline == null || context.levelState().cameraRenderState == null || context.levelState().cameraRenderState.pos == null
                || mc.level == null || mc.player == null || !(mc.hitResult instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK || !outline.pos().equals(hit.getBlockPos())) return true;

            final BlockPos pos = hit.getBlockPos();
            final BlockState state = mc.level.getBlockState(pos);
            final BlockState preview = preview(mc.level, state, mc.player, hit);
            if (preview == null) return true;
            if (state.getBlock() instanceof CropPlant)
            {
                draw(context, pos, preview, 0xaaffffff);
                draw(context, pos.above(), preview.setValue(CropState.PART, WildCropSeason.Part.TOP), 0xaaffffff);
            }
            else draw(context, pos, preview, state.getBlock() instanceof Firepit ? 0x54ffffff : 0xaaffffff);
            return false;
        });
    }

    static BlockState preview(Level level, BlockState state, Player player, BlockHitResult hit)
    {
        final ItemStack held = player.getMainHandItem();
        final BlockPos pos = hit.getBlockPos();
        if (state.getBlock() instanceof Firepit pit)
        {
            final Block target = pit.attachment(held);
            return target == null ? null : target.withPropertiesOf(state);
        }
        if (state.getBlock() instanceof CropPlant crop && crop.canStake(state, level, pos, held))
            return state.setValue(CropState.STICK, true);
        return Wattle.preview(state, pos, player, held, hit);
    }

    private static void draw(LevelSubmitContext context, BlockPos pos, BlockState state, int tint)
    {
        final var model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
        final var parts = new ArrayList<BlockStateModelPart>();
        model.collectParts(RandomSource.create(state.getSeed(pos)), parts);
        final var camera = context.levelState().cameraRenderState.pos;
        final var pose = context.poseStack();
        pose.pushPose();
        pose.translate(pos.getX() - camera.x - 0.001, pos.getY() - camera.y - 0.001, pos.getZ() - camera.z - 0.001);
        pose.scale(1.002f, 1.002f, 1.002f);
        context.submitNodeCollector().submitBlockModel(pose, RenderTypes.translucentMovingBlock(), parts, BlockModelRenderState.EMPTY_TINTS,
            0xF000F0, OverlayTexture.NO_OVERLAY, tint);
        pose.popPose();
    }

    private InteractionPreview() {}
}

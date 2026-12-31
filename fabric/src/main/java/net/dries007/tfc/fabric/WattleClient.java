/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Draw the prospective wattle model instead of the normal outline when an interaction is valid. */
final class WattleClient
{
    static void register()
    {
        LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register((context,outline)->{
            Minecraft mc=Minecraft.getInstance();
            if(outline==null || context.levelState().cameraRenderState==null || context.levelState().cameraRenderState.pos==null
                || mc.level==null || mc.player==null || !(mc.hitResult instanceof BlockHitResult hit)
                || hit.getType()!=HitResult.Type.BLOCK || !outline.pos().equals(hit.getBlockPos())) return true;
            var pos=hit.getBlockPos(); var current=mc.level.getBlockState(pos);
            var preview=Wattle.preview(current,pos,mc.player,mc.player.getMainHandItem(),hit);
            if(preview==null) return true;
            var model=mc.getModelManager().getBlockStateModelSet().get(preview);
            var parts=new ArrayList<BlockStateModelPart>();
            model.collectParts(RandomSource.create(preview.getSeed(pos)),parts);
            var camera=context.levelState().cameraRenderState.pos;
            var pose=context.poseStack(); pose.pushPose();
            pose.translate(pos.getX()-camera.x-0.001,pos.getY()-camera.y-0.001,pos.getZ()-camera.z-0.001);
            pose.scale(1.002f,1.002f,1.002f);
            context.submitNodeCollector().submitBlockModel(pose,RenderTypes.translucentMovingBlock(),parts,new int[0],0xF000F0,OverlayTexture.NO_OVERLAY,0xAAFFFFFF);
            pose.popPose();
            return false;
        });
    }
    private WattleClient() {}
}

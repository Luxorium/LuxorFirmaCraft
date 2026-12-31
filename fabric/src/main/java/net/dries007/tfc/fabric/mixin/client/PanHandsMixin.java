/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.dries007.tfc.fabric.OrePan;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.state.level.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A pan in the main hand is held in both hands, and moves in circles while sifting. From TFC's RenderHelpers. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class PanHandsMixin
{
    @Shadow private void submitMapHand(PoseStack pose, SubmitNodeCollector nodes, int light, HumanoidArm arm, PlayerRenderState player) { throw new AssertionError(); }

    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void lfc$pan(PlayerRenderState player, FirstPersonHandsAndItemsRenderState state, float partial, float pitch, InteractionHand hand, float swing,
        ItemStack stack, float equip, PoseStack pose, SubmitNodeCollector nodes, int light, CallbackInfo ci)
    {
        if (!OrePan.isPan(state.mainHandItem) || state.isScoping || player.avatarRenderState == null) return;
        ci.cancel();
        if (hand != InteractionHand.MAIN_HAND) return;
        final float root = Mth.sqrt(swing);
        pose.pushPose();
        pose.translate(0f, 0.1f * Mth.sin(swing * Mth.PI), -0.4f * Mth.sin(root * Mth.PI));
        final float tilt = -Mth.cos(Math.clamp(1.1f - pitch / 45f, 0f, 1f) * Mth.PI) * 0.5f + 0.5f;
        pose.translate(0f, 0.04f + equip * -1.2f + tilt * -0.5f, -0.72f);
        pose.rotateDegrees(Axis.XP, Math.clamp(tilt, 0.3f, 0.51f) * 85f);
        if (!player.avatarRenderState.isInvisible)
        {
            pose.pushPose();
            pose.rotateDegrees(Axis.YP, 90f);
            submitMapHand(pose, nodes, light, HumanoidArm.RIGHT, player);
            submitMapHand(pose, nodes, light, HumanoidArm.LEFT, player);
            pose.popPose();
        }
        final float circle = state.useItemRemainingTicks * Mth.PI / 10f;
        if (circle > 0) pose.translate(0.1f * Mth.cos(circle), 0f, 0.1f * Mth.sin(circle));
        pose.rotateDegrees(Axis.XP, Mth.sin(root * Mth.PI) * 20f);
        pose.scale(2f, 2f, 2f);
        state.mainHandRenderState.submit(pose, nodes, light, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }
}

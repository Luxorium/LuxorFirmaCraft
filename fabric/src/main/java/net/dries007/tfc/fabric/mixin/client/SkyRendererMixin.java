/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin.client;

import net.dries007.tfc.fabric.SkyClient;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.world.level.MoonPhase;
import org.joml.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;

@Mixin(SkyRenderer.class)
abstract class SkyRendererMixin
{
    @Inject(method = "close", at = @At("HEAD"))
    private void tfc$closeStars(CallbackInfo ci) { SkyClient.clearStars(); }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void lfc$positions(net.minecraft.client.multiplayer.ClientLevel level, float partialTick, net.minecraft.client.Camera camera,
        net.minecraft.client.renderer.state.level.SkyRenderState state, CallbackInfo ci) { SkyClient.extract(level, partialTick, camera.position(), state); }

    @WrapOperation(method = "renderSunMoonAndStars", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;rotateDegrees(Lcom/mojang/math/Axis;F)V"))
    private void lfc$noFixedAxis(PoseStack stack, Axis axis, float degrees, Operation<Void> original) { if (!SkyClient.active()) original.call(stack, axis, degrees); }

    @WrapOperation(method = "renderSunMoonAndStars", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;rotate(Lcom/mojang/math/Axis;F)V", ordinal = 0))
    private void lfc$sun(PoseStack stack, Axis axis, float angle, Operation<Void> original) { if (SkyClient.active()) SkyClient.rotateSun(stack); else original.call(stack, axis, angle); }

    @WrapOperation(method = "renderSunMoonAndStars", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;rotate(Lcom/mojang/math/Axis;F)V", ordinal = 1))
    private void lfc$moon(PoseStack stack, Axis axis, float angle, Operation<Void> original) { if (SkyClient.active()) SkyClient.rotateMoon(stack); else original.call(stack, axis, angle); }

    @WrapOperation(method = "renderSunMoonAndStars", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;rotate(Lcom/mojang/math/Axis;F)V", ordinal = 2))
    private void lfc$starsTurn(PoseStack stack, Axis axis, float angle, Operation<Void> original) { if (SkyClient.active()) SkyClient.rotateStars(stack); else original.call(stack, axis, angle); }

    @WrapOperation(method = "renderSunMoonAndStars", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SkyRenderer;renderMoon(Lcom/mojang/renderpearl/api/commands/RenderPass;Lnet/minecraft/world/level/MoonPhase;FLcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void lfc$fainterByDay(SkyRenderer sky, RenderPass pass, MoonPhase phase, float brightness, PoseStack stack, Operation<Void> original)
    { original.call(sky, pass, phase, brightness * SkyClient.moonAlpha(), stack); }

    @WrapOperation(method = "renderSunMoonAndStars", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SkyRenderer;renderStars(Lcom/mojang/renderpearl/api/commands/RenderPass;FLcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void lfc$starCatalog(SkyRenderer sky, RenderPass pass, float brightness, PoseStack stack, Operation<Void> original)
    {
        if (!SkyClient.active() || SkyClient.stars().isEmpty()) { original.call(sky, pass, brightness, stack); return; }
        try
        {
            for (SkyClient.StarGroup group : SkyClient.stars())
            {
                SkyClient.drawing = group;
                original.call(sky, pass, brightness, stack);
            }
        }
        finally { SkyClient.drawing = null; }
    }

    @ModifyExpressionValue(method = "renderStars", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/SkyRenderer;starIndexCount:I"))
    private int lfc$starCount(int original) { return SkyClient.drawing == null ? original : SkyClient.drawing.indices(); }

    @ModifyExpressionValue(method = "renderStars", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/SkyRenderer;starBuffer:Lcom/mojang/renderpearl/api/buffers/GpuBuffer;"))
    private com.mojang.renderpearl.api.buffers.GpuBuffer lfc$starBuffer(com.mojang.renderpearl.api.buffers.GpuBuffer original)
    { return SkyClient.drawing == null ? original : SkyClient.drawing.buffer(); }

    @WrapOperation(method = "renderStars", at = @At(value = "NEW", target = "(FFFF)Lorg/joml/Vector4f;"))
    private Vector4f lfc$starColor(float r, float g, float b, float a, Operation<Vector4f> original)
    {
        final SkyClient.StarGroup group = SkyClient.drawing;
        return group == null ? original.call(r, g, b, a) : original.call(r * group.red(), g * group.green(), b * group.blue(), a * group.alpha());
    }

    @WrapOperation(method = "renderSunriseAndSunset", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;rotateDegrees(Lcom/mojang/math/Axis;F)V", ordinal = 0))
    private void lfc$sunriseBelowSun(PoseStack stack, Axis axis, float degrees, Operation<Void> original)
    { if (SkyClient.active()) SkyClient.rotateSunrise(stack); original.call(stack, axis, degrees); }

    @WrapOperation(method = "renderSunriseAndSunset", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;rotateDegrees(Lcom/mojang/math/Axis;F)V", ordinal = 1))
    private void lfc$sunriseSide(PoseStack stack, Axis axis, float degrees, Operation<Void> original) { if (!SkyClient.active()) original.call(stack, axis, degrees); }
}

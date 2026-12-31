/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin.client;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.dries007.tfc.fabric.*;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.world.level.biome.Biome;

@Mixin(WeatherEffectRenderer.class)
abstract class WeatherEffectMixin
{
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getPrecipitationAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;"))
    private Biome.Precipitation lfc$fading(net.minecraft.client.multiplayer.ClientLevel level, net.minecraft.core.BlockPos pos, Operation<Biome.Precipitation> original)
    { return WeatherView.falling(level, pos, original.call(level, pos)); }

    @ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE", target = "Ljava/lang/Integer;intValue()I"))
    private int lfc$radius(int radius) { return WeatherView.radius(radius); }

    @WrapOperation(method = "prepare", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/TextureManager;getTexture(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/texture/TextureHandle;"))
    private TextureHandle lfc$heavier(TextureManager manager, net.minecraft.resources.Identifier id, Operation<TextureHandle> original) { return original.call(manager, WeatherView.texture(id)); }

    @ModifyConstant(method = "createSnowColumnInstance", constant = @Constant(floatValue = 512f))
    private float lfc$blownSnow(float ticks) { return ticks / WeatherView.snowSpeed(); }

    @WrapOperation(method = "prepareInstances", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;addVertex(FFF)Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
    private VertexConsumer lfc$slanted(VertexConsumer out, float x, float y, float z, Operation<VertexConsumer> original,
        @Local WeatherEffectRenderer.ColumnInstance column, @Local(argsOnly = true) net.minecraft.world.phys.Vec3 camera, @Local(argsOnly = true, ordinal = 0) float alpha)
    {
        final var slant = WeatherView.slant(alpha < 1, column.topY() - column.bottomY());
        final float side = Math.abs(y - (float) (column.topY() - camera.y)) < 0.01f ? -0.5f : 0.5f;
        return original.call(out, x + slant.x * side, y, z + slant.y * side);
    }
}

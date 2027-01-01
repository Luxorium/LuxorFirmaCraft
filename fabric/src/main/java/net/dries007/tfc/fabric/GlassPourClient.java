/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.Registry;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Poured glass: the surface rising in a basin, and the lump that flattens and spreads over a table. */
final class GlassPourClient implements BlockEntityRenderer<GlassPour.Data, GlassPourClient.State>
{
    static void register()
    {
        // Every renderer needs its own factory in the registry
        final BlockEntityRendererProvider<GlassPour.Data, State> basin = context -> new GlassPourClient(), table = context -> new GlassPourClient();
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("glass_basin"), basin);
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("hot_poured_glass"), table);
    }

    static final class State extends BlockEntityRenderState
    {
        boolean visible, surface;
        float side, top;
        TextureAtlasSprite sprite;
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(GlassPour.Data data, State state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(data, state, partial, camera, overlay);
        state.visible = true;
        state.surface = data.basin;
        state.side = 0;
        String texture = "block/glass/3";
        if (data.basin)
        {
            state.visible = data.initialized;
            state.top = Math.min(data.animation, 60) / 60f;
        }
        else
        {
            final float progress = (40f - data.animation) / 40f;
            if (data.initial)
            {
                state.side = Mth.lerp(data.initialized ? progress : 0f, 4f, 0f) / 16f;
                state.top = Mth.lerp(data.initialized ? progress : 0f, 8f, 1f) / 16f;
            }
            else
            {
                texture = "block/glass/1";
                state.visible = progress > 0f;
                state.top = Mth.lerp(progress, 0.025f, 1f / 16f);
            }
        }
        state.sprite = Minecraft.getInstance().getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_BLOCKS, LFC.id(texture)));
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
    {
        if (!state.visible) return;
        final float a = state.side, b = 1f - state.side, top = state.top;
        final boolean surface = state.surface;
        final int light = state.lightCoords;
        final TextureAtlasSprite sprite = state.sprite;
        collector.submitCustomGeometry(pose, RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS), (matrix, out) -> {
            quad(out, matrix, sprite, light, b - a, b - a, 0, 1, 0, a, top, a, a, top, b, b, top, b, b, top, a);
            if (surface) return;
            quad(out, matrix, sprite, light, b - a, b - a, 0, -1, 0, a, 0, b, a, 0, a, b, 0, a, b, 0, b);
            quad(out, matrix, sprite, light, b - a, top, 0, 0, -1, b, top, a, b, 0, a, a, 0, a, a, top, a);
            quad(out, matrix, sprite, light, b - a, top, 0, 0, 1, a, top, b, a, 0, b, b, 0, b, b, top, b);
            quad(out, matrix, sprite, light, b - a, top, -1, 0, 0, a, top, a, a, 0, a, a, 0, b, a, top, b);
            quad(out, matrix, sprite, light, b - a, top, 1, 0, 0, b, top, b, b, 0, b, b, 0, a, b, top, a);
        });
    }

    private static void quad(VertexConsumer out, PoseStack.Pose pose, TextureAtlasSprite sprite, int light, float width, float height, float nx, float ny, float nz, float... corners)
    {
        for (int i = 0; i < 4; i++)
        {
            final float u = sprite.getU(i < 2 ? 0 : width), v = sprite.getV(i == 1 || i == 2 ? height : 0);
            out.addVertex(pose, corners[3 * i], corners[3 * i + 1], corners[3 * i + 2]).setColor(0xffffffff).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        }
    }
}

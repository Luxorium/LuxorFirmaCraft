/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.transfer.v1.client.fluid.FluidVariantRendering;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Original pot contents: stacked ingredients, a liquid surface, and jam/soup output. */
final class FirepitPotRenderer implements BlockEntityRenderer<FirepitPotData, FirepitPotRenderer.State>
{
    private static final Identifier WATER = Identifier.parse("minecraft:block/water_still");
    static void register()
    {
        BlockEntityRendererProvider<FirepitPotData, State> renderer = FirepitPotRenderer::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("pot"), renderer);
    }
    static final class State extends BlockEntityRenderState
    {
        final ItemStackRenderState[] items = {new ItemStackRenderState(), new ItemStackRenderState(), new ItemStackRenderState(), new ItemStackRenderState(), new ItemStackRenderState()};
        int surfaceColor, direction = -1;
        boolean surface;
        float height, u0, u1, v0, v1;
    }
    private final ItemModelResolver models;
    FirepitPotRenderer(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(FirepitPotData data, State state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(data, state, partial, camera, overlay);
        state.direction = data.getBlockState().getBlock() instanceof FirepitStovePot
            ? data.getBlockState().getValue(HORIZONTAL_FACING).get2DDataValue() : -1;
        for (int i = 0; i < 5; i++)
        {
            state.items[i].clear(); var stack = data.inventory.getItem(i + 4);
            if (!stack.isEmpty()) models.updateForTopItem(state.items[i], stack, ItemDisplayContext.FIXED, data.getLevel(), null, i);
        }
        int kind = data.visualKind();
        Identifier texture = kind == 3 ? Identifier.tryParse(data.visualTexture()) : WATER;
        state.surface = kind > 0 && texture != null && (kind != 1 || !data.visualFluid().isBlank());
        if (!state.surface) return;
        TextureAtlasSprite sprite = Minecraft.getInstance().getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_BLOCKS, texture));
        state.u0 = sprite.getU0(); state.u1 = sprite.getU1(); state.v0 = sprite.getV0(); state.v1 = sprite.getV1();
        state.height = kind == 3 ? (7f + 3f * Math.clamp(data.visualServings(), 0, 4) / 4f) / 16f : .625f;
        state.surfaceColor = kind == 3 ? 0xffffffff : kind == 2 ? 0xffa64214 : fluidColor(data);
    }
    private static int fluidColor(FirepitPotData data) { return fluidColor(data.visualFluid(), data); }
    static int fluidColor(FluidVariant fluid, net.minecraft.world.level.block.entity.BlockEntity data)
    {
        if (fluid.isBlank()) return 0xffffffff;
        if (fluid.isOf(Fluids.WATER) && data.getLevel() instanceof BlockAndTintGetter view)
            return 0xff000000 | BiomeColors.getAverageWaterColor(view, data.getBlockPos());
        for (Liquids.Entry entry : Liquids.ENTRIES)
            if (fluid.isOf(entry.still()) || fluid.isOf(entry.flowing())) return entry.definition().color();
        int color = FluidVariantRendering.getColor(fluid);
        return (color & 0xff000000) == 0 ? color | 0xff000000 : color;
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
    {
        pose.pushPose();
        if (state.direction >= 0)
        {
            pose.translate(0, .4375, 0);
            Direction facing = Direction.from2DDataValue(state.direction);
            pose.translate(facing.getStepX() / 16d, 0, facing.getStepZ() / 16d);
        }
        if (state.surface)
        {
            float y = state.height, u0 = state.u0, u1 = state.u1, v0 = state.v0, v1 = state.v1;
            int color = state.surfaceColor, light = state.lightCoords;
            collector.submitCustomGeometry(pose, RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS), (matrix, vertex) -> {
                faceVertex(vertex, matrix, .3125f, y, .3125f, u0, v0, color, light);
                faceVertex(vertex, matrix, .3125f, y, .6875f, u0, v1, color, light);
                faceVertex(vertex, matrix, .6875f, y, .6875f, u1, v1, color, light);
                faceVertex(vertex, matrix, .6875f, y, .3125f, u1, v0, color, light);
            });
        }
        int ordinal = 0;
        for (ItemStackRenderState item : state.items)
        {
            if (item.isEmpty()) continue;
            pose.pushPose(); pose.translate(.5, .463125, .5); pose.scale(.3f, .3f, .3f);
            pose.rotateDegrees(Axis.XP, 90f); pose.rotateDegrees(Axis.ZP, 180f);
            pose.translate(0, 0, -.12f * ++ordinal);
            item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0); pose.popPose();
        }
        pose.popPose();
    }
    private static void faceVertex(VertexConsumer vertex, PoseStack.Pose pose, float x, float y, float z, float u, float v, int color, int light)
    {
        vertex.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
    }
}

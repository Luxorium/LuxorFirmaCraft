/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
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
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Quern stone and ingredients use synchronized server rotation, including network speed. */
final class PotteryQuernClient implements BlockEntityRenderer<PotteryQuern.QuernEntity, PotteryQuernClient.State>
{
    static void register()
    {
        final BlockEntityRendererProvider<PotteryQuern.QuernEntity, State> renderer = PotteryQuernClient::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("quern"), renderer);
    }
    static final class State extends BlockEntityRenderState
    {
        final ItemStackRenderState handstone = new ItemStackRenderState();
        final ItemStackRenderState input = new ItemStackRenderState();
        final ItemStackRenderState output = new ItemStackRenderState();
        float angle;
        int outputCount;
        boolean connected;
        boolean connector;
        float u0, u1, v0, v1;
    }
    private final ItemModelResolver models;
    private PotteryQuernClient(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(PotteryQuern.QuernEntity entity, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(entity, state, partialTick, camera, overlay);
        state.handstone.clear(); state.input.clear(); state.output.clear();
        if (entity.getLevel() == null) return;
        final ItemStack handstone = entity.renderItem(0), input = entity.renderItem(1), output = entity.renderItem(2);
        if (!handstone.isEmpty()) models.updateForTopItem(state.handstone, handstone, ItemDisplayContext.FIXED, entity.getLevel(), null, 0);
        if (!input.isEmpty()) models.updateForTopItem(state.input, input, ItemDisplayContext.FIXED, entity.getLevel(), null, 1);
        if (!output.isEmpty()) models.updateForTopItem(state.output, output, ItemDisplayContext.FIXED, entity.getLevel(), null, 2);
        state.outputCount = Math.min(64, output.getCount());
        state.angle = entity.renderAngle(partialTick);
        state.connected = entity.renderNetwork();
        state.connector = false;
        final var above = entity.getLevel().getBlockState(entity.getBlockPos().above());
        if (state.connected && above.getBlock() instanceof MechanicalAxle.Shaft)
        {
            final var id = BuiltInRegistries.BLOCK.getKey(above.getBlock());
            final String path = id.getPath();
            final String wood = path.substring(path.lastIndexOf('/') + 1);
            final var sprite = Minecraft.getInstance().getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_BLOCKS, LFC.id("block/wood/sheet/" + wood)));
            state.u0 = sprite.getU(0f); state.u1 = sprite.getU(.25f);
            state.v0 = sprite.getV(0f); state.v1 = sprite.getV(.5f);
            state.connector = true;
        }
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
    {
        if (state.connector)
        {
            pose.pushPose(); pose.translate(.5, 0, .5); pose.rotateDegrees(Axis.YP, (float) Math.toDegrees(-state.angle)); pose.translate(-.5, 0, -.5);
            final int light = state.lightCoords;
            final float u0 = state.u0, u1 = state.u1, v0 = state.v0, v1 = state.v1;
            collector.submitCustomGeometry(pose, RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS), (matrix, out) -> {
                quad(out, matrix, .375f,.5f,.375f, .625f,1f,.375f, u0,u1,v0,v1, 0,0,-1, light);
                quad(out, matrix, .625f,.5f,.625f, .375f,1f,.625f, u0,u1,v0,v1, 0,0,1, light);
                side(out, matrix, .375f,.5f,.625f, .375f,1f,.375f, u0,u1,v0,v1, -1,0,0, light);
                side(out, matrix, .625f,.5f,.375f, .625f,1f,.625f, u0,u1,v0,v1, 1,0,0, light);
                top(out, matrix, .375f,.625f,1f, u0,u1,v0,v1, 1, light);
                top(out, matrix, .375f,.625f,.5f, u0,u1,v0,v1, -1, light);
            });
            pose.popPose();
        }
        for (int i = 0; i < state.outputCount && !state.output.isEmpty(); i++)
        {
            pose.pushPose();
            switch (i / 16)
            {
                case 0 -> { pose.translate(.125, .625, .125 + .046875 * i); pose.rotateDegrees(Axis.XP, 75f); }
                case 1 -> { pose.translate(.125 + .046875 * (i - 16), .625, .875); pose.rotateDegrees(Axis.YP, 90f); pose.rotateDegrees(Axis.XP, 75f); }
                case 2 -> { pose.translate(.875, .625, .875 - .046875 * (i - 32)); pose.rotateDegrees(Axis.YP, 180f); pose.rotateDegrees(Axis.XP, 75f); }
                default -> { pose.translate(.875 - .046875 * (i - 48), .625, .125); pose.rotateDegrees(Axis.YP, 270f); pose.rotateDegrees(Axis.XP, 75f); }
            }
            pose.scale(.125f, .125f, .125f);
            state.output.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
        if (!state.handstone.isEmpty())
        {
            pose.pushPose(); pose.translate(.5, .705, .5);
            pose.rotateDegrees(Axis.YP, (float) Math.toDegrees(-state.angle));
            pose.scale(1.25f, 1.25f, 1.25f);
            state.handstone.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
        if (!state.input.isEmpty())
        {
            pose.pushPose(); pose.translate(.5, state.handstone.isEmpty() ? .75 : .875, .5);
            if (state.connected) { pose.rotateDegrees(Axis.ZP, 90f); pose.scale(.8f, .8f, .8f); }
            else { pose.rotateDegrees(Axis.YP, 45f); pose.scale(.5f, .5f, .5f); }
            state.input.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
    }
    private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v, float nx, float ny, float nz, int light)
    { out.addVertex(pose, x, y, z).setColor(0xffffffff).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz); }
    private static void quad(VertexConsumer out, PoseStack.Pose pose, float x0, float y0, float z, float x1, float y1, float unusedZ,
        float u0, float u1, float v0, float v1, float nx, float ny, float nz, int light)
    {
        vertex(out, pose, x0,y0,z,u0,v1,nx,ny,nz,light); vertex(out, pose, x1,y0,z,u1,v1,nx,ny,nz,light);
        vertex(out, pose, x1,y1,z,u1,v0,nx,ny,nz,light); vertex(out, pose, x0,y1,z,u0,v0,nx,ny,nz,light);
    }
    private static void side(VertexConsumer out, PoseStack.Pose pose, float x, float y0, float z0, float unusedX, float y1, float z1,
        float u0, float u1, float v0, float v1, float nx, float ny, float nz, int light)
    {
        vertex(out, pose, x,y0,z0,u0,v1,nx,ny,nz,light); vertex(out, pose, x,y0,z1,u1,v1,nx,ny,nz,light);
        vertex(out, pose, x,y1,z1,u1,v0,nx,ny,nz,light); vertex(out, pose, x,y1,z0,u0,v0,nx,ny,nz,light);
    }
    private static void top(VertexConsumer out, PoseStack.Pose pose, float lo, float hi, float y,
        float u0, float u1, float v0, float v1, float ny, int light)
    {
        vertex(out, pose, lo,y,lo,u0,v0,0,ny,0,light); vertex(out, pose, hi,y,lo,u1,v0,0,ny,0,light);
        vertex(out, pose, hi,y,hi,u1,v1,0,ny,0,light); vertex(out, pose, lo,y,hi,u0,v1,0,ny,0,light);
    }
}

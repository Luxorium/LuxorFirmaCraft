/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.joml.Quaternionf;

final class FieldGuideBlockEntityPreview extends PictureInPictureRenderer<FieldGuideBlockEntityPreview.State>
{
    record State(BlockEntityRenderState blockEntity, int rotation, int x0, int y0, int x1, int y1, float scale,
                 ScreenRectangle scissorArea, ScreenRectangle bounds) implements PictureInPictureRenderState {}

    private final BlockEntityRenderDispatcher dispatcher;
    private FieldGuideBlockEntityPreview(BlockEntityRenderDispatcher dispatcher) { this.dispatcher = dispatcher; }

    static void register()
    {
        PictureInPictureRendererRegistry.register(context -> new FieldGuideBlockEntityPreview(context.minecraft().getBlockEntityRenderDispatcher()));
    }

    static void anvil(GuiGraphicsExtractor gui, float x, float y, float unit, int rotation)
    {
        final Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null) return;
        final var block = BuiltInRegistries.BLOCK.getOptional(Identifier.parse("tfc:rock/anvil/gabbro")).orElse(null);
        if (!(block instanceof AnvilBlock)) return;
        final BlockPos pos = client.player.blockPosition();
        final AnvilData anvil = new AnvilData(pos, block.defaultBlockState());
        anvil.inventory.setItem(AnvilData.MAIN, FieldGuidePages.stack("tfc:metal/ingot/copper"));
        anvil.inventory.setItem(AnvilData.HAMMER, FieldGuidePages.stack("tfc:stone/hammer/igneous_extrusive"));
        anvil.inventory.setItem(AnvilData.FLUX, FieldGuidePages.stack("tfc:powder/flux"));
        anvil.setLevel(client.level);
        submit(gui, anvil, x, y, unit, rotation, 1f, 0, false);
    }

    static void mechanical(GuiGraphicsExtractor gui, String specification, float x, float y, float unit, int rotation, int ticks)
    {
        final Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null) return;
        final int bracket = specification.indexOf('[');
        final Identifier id = Identifier.tryParse(bracket < 0 ? specification : specification.substring(0, bracket));
        final var block = id == null ? null : BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        if (!(block instanceof net.minecraft.world.level.block.EntityBlock entityBlock)) return;
        var state = block.defaultBlockState();
        if (bracket >= 0 && specification.endsWith("]"))
        {
            final java.util.Map<String, String> properties = new java.util.HashMap<>();
            for (String part : specification.substring(bracket + 1, specification.length() - 1).split(","))
            {
                final String[] pair = part.split("=", 2);
                if (pair.length == 2) properties.put(pair[0].trim(), pair[1].trim());
            }
            state = new net.minecraft.world.item.component.BlockItemStateProperties(properties).apply(state);
        }
        final var entity = entityBlock.newBlockEntity(client.player.blockPosition(), state);
        if (entity == null) return;
        if (entity instanceof MechanicalWindmill.Data windmill)
        {
            for (int i = 0; i < 5; i++) windmill.addBlade(FieldGuidePages.stack("tfc:windmill_blade/white"));
        }
        entity.setLevel(client.level);
        submit(gui, entity, x, y, unit, rotation, entity instanceof MechanicalWindmill.Data ? 7f : 2f, ticks, false);
    }

    static void quern(GuiGraphicsExtractor gui, float x, float y, float unit, int rotation, int ticks)
    {
        final Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null) return;
        final var block = BuiltInRegistries.BLOCK.getOptional(LFC.id("quern")).orElse(null);
        if (!(block instanceof net.minecraft.world.level.block.EntityBlock entityBlock)) return;
        final var entity = entityBlock.newBlockEntity(client.player.blockPosition(), block.defaultBlockState());
        if (entity == null) return;
        entity.setLevel(client.level);
        submit(gui, entity, x, y, unit, rotation, 2f, ticks, true);
    }

    private static <E extends net.minecraft.world.level.block.entity.BlockEntity> void submit(
        GuiGraphicsExtractor gui, E entity, float x, float y, float unit, int rotation, float extent, int ticks, boolean quern)
    {
        final Minecraft client = Minecraft.getInstance();
        final BlockEntityRenderer<E, ?> renderer = client.getBlockEntityRenderDispatcher().getRenderer(entity);
        if (renderer == null) return;
        final BlockEntityRenderState state = extract(renderer, entity, gui.partialTicks());
        state.lightCoords = 0x00f000f0;
        final float angle = ticks * 0.03f;
        if (state instanceof MechanicalClient.WindState wind) wind.angle = angle;
        if (state instanceof MechanicalClient.ShaftState shaft) shaft.angle = angle;
        if (state instanceof MechanicalCrankClient.State crank)
        {
            final float turn = (float) Math.PI * 2;
            float directed = crank.facing == net.minecraft.core.Direction.NORTH || crank.facing == net.minecraft.core.Direction.EAST ? -angle : angle;
            crank.angle = ((directed + (float) Math.PI) % turn + turn) % turn;
            crank.pump = false;
        }
        if (quern && state instanceof PotteryQuernClient.State stone)
        {
            stone.angle = angle;
            stone.connected = true;
            client.getItemModelResolver().updateForTopItem(stone.handstone, FieldGuidePages.stack("tfc:handstone"),
                net.minecraft.world.item.ItemDisplayContext.FIXED, client.level, null, 0);
            final var sprite = client.getAtlasManager().get(new net.minecraft.client.resources.model.sprite.SpriteId(
                net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS, LFC.id("block/wood/sheet/oak")));
            stone.u0 = sprite.getU(0f); stone.u1 = sprite.getU(.25f);
            stone.v0 = sprite.getV(0f); stone.v1 = sprite.getV(.5f); stone.connector = true;
        }
        final int radius = Math.max(1, (int) Math.ceil(unit * extent));
        final int x0 = Math.round(x) - radius, y0 = Math.round(y) - radius, x1 = Math.round(x) + radius, y1 = Math.round(y) + radius;
        final ScreenRectangle scissor = gui.scissorStack.peek();
        gui.guiRenderState.addPicturesInPictureState(new State(state, rotation, x0, y0, x1, y1, unit * 0.7071f,
            scissor, PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissor)));
    }

    private static <E extends net.minecraft.world.level.block.entity.BlockEntity, S extends BlockEntityRenderState> S extract(
        BlockEntityRenderer<E, S> renderer, E entity, float partial)
    {
        final S state = renderer.createRenderState();
        renderer.extractRenderState(entity, state, partial, Minecraft.getInstance().player.position(), null);
        return state;
    }

    @Override public Class<State> getRenderStateClass() { return State.class; }
    @Override protected String getTextureLabel() { return "tfc guide block entity"; }
    @Override protected float getTranslateY(int height, int guiScale) { return height / 2f; }
    @Override protected void renderToTexture(State state, PoseStack pose, SubmitNodeCollector collector)
    {
        Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
        pose.scale(1, -1, 1);
        pose.rotateDegrees(Axis.XP, 30);
        pose.rotateDegrees(Axis.YP, 315 - 90 * state.rotation());
        pose.translate(-0.5, -0.5, -0.5);
        final CameraRenderState camera = new CameraRenderState();
        camera.orientation = new Quaternionf();
        dispatcher.submit(state.blockEntity(), pose, collector, camera);
    }
}

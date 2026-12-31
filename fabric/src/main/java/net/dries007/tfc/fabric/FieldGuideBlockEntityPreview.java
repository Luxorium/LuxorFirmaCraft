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
        final BlockEntityRenderer<AnvilData, ?> renderer = client.getBlockEntityRenderDispatcher().getRenderer(anvil);
        if (renderer == null) return;
        final BlockEntityRenderState state = extract(renderer, anvil, gui.partialTicks());
        state.lightCoords = 0x00f000f0;
        final int radius = Math.max(1, (int) Math.ceil(unit));
        final int x0 = Math.round(x) - radius, y0 = Math.round(y) - radius, x1 = Math.round(x) + radius, y1 = Math.round(y) + radius;
        final ScreenRectangle scissor = gui.scissorStack.peek();
        gui.guiRenderState.addPicturesInPictureState(new State(state, rotation, x0, y0, x1, y1, unit * 0.7071f,
            scissor, PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissor)));
    }

    private static <S extends BlockEntityRenderState> S extract(BlockEntityRenderer<AnvilData, S> renderer, AnvilData anvil, float partial)
    {
        final S state = renderer.createRenderState();
        renderer.extractRenderState(anvil, state, partial, Minecraft.getInstance().player.position(), null);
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

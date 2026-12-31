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
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

final class FieldGuideWheelPreview extends PictureInPictureRenderer<FieldGuideWheelPreview.State>
{
    private static final Identifier TEXTURE = LFC.id("textures/entity/water_wheel/oak.png");
    record State(int rotation, float angle, int x0, int y0, int x1, int y1, float scale,
                 ScreenRectangle scissorArea, ScreenRectangle bounds) implements PictureInPictureRenderState {}
    private final FieldGuideWheelModel model;
    private FieldGuideWheelPreview(FieldGuideWheelModel model) { this.model = model; }

    static void register()
    {
        // The GUI renderer is constructed before the first entity model resource reload.
        PictureInPictureRendererRegistry.register(context -> new FieldGuideWheelPreview(new FieldGuideWheelModel(FieldGuideWheelModel.createBodyLayer().bakeRoot())));
    }

    static void draw(GuiGraphicsExtractor gui, float x, float y, float unit, int rotation, int ticks)
    {
        final int radius = Math.max(1, (int) Math.ceil(unit * 3.4f));
        final int x0 = Math.round(x) - radius, y0 = Math.round(y) - radius, x1 = Math.round(x) + radius, y1 = Math.round(y) + radius;
        final ScreenRectangle scissor = gui.scissorStack.peek();
        gui.guiRenderState.addPicturesInPictureState(new State(rotation, ticks * 0.03f, x0, y0, x1, y1, unit * 0.7071f,
            scissor, PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissor)));
    }

    @Override public Class<State> getRenderStateClass() { return State.class; }
    @Override protected String getTextureLabel() { return "tfc guide water wheel"; }
    @Override protected float getTranslateY(int height, int guiScale) { return height / 2f; }
    @Override protected void renderToTexture(State state, PoseStack pose, SubmitNodeCollector collector)
    {
        Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
        pose.scale(1, -1, 1);
        pose.rotateDegrees(Axis.XP, 30);
        pose.rotateDegrees(Axis.YP, 315 - 90 * state.rotation());
        pose.translate(0, -1, 0);
        collector.submitModel(model, state.angle(), pose, RenderTypes.entityCutout(TEXTURE), 0x00f000f0, OverlayTexture.NO_OVERLAY, 0);
    }
}

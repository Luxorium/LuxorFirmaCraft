/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

/** Entity page layout; missing native entity types are explicitly identified. */
final class FieldGuideEntityFigure implements FieldGuidePages.Figure
{
    private final Font font;
    private final Component title;
    private final Entity entity;
    private final float requestedScale;
    private final IntSupplier ticks;
    private final boolean rotate;
    private final float defaultRotation;
    private boolean failed;

    FieldGuideEntityFigure(Font font, Component title, Entity entity, float requestedScale, IntSupplier ticks, boolean rotate, float defaultRotation)
    {
        this.font = font;
        this.title = title;
        this.entity = entity;
        this.requestedScale = requestedScale;
        this.ticks = ticks;
        this.rotate = rotate;
        this.defaultRotation = defaultRotation;
    }

    @Override public boolean fullWidth() { return true; }
    @Override public int textOffset(int size) { return 115; }

    private void unavailable(GuiGraphicsExtractor gui, int left, int top)
    {
        final var lines = font.split(Component.translatable("tfc.fabric.guide.entity_unavailable"), 98);
        int y = top + 60 - lines.size() * font.lineHeight / 2;
        for (var line : lines)
        {
            gui.centeredText(font, line, left + 58, y, 0xff80584a);
            y += font.lineHeight;
        }
    }

    @Override public void draw(GuiGraphicsExtractor gui, int x, int y, int size)
    {
        final int left = x + (size - 116) / 2;
        gui.centeredText(font, title, left + 58, y, 0xff292016);
        gui.outline(left + 5, y + 7, 106, 106, 0xffa78962);
        if (entity == null || failed)
        {
            unavailable(gui, left, y);
            return;
        }
        try
        {
            final float dimension = Math.max(1f, Math.max(entity.getBbHeight(), entity.getBbWidth()));
            final float scale = 80f / dimension * requestedScale;
            final var state = Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(entity, 1f);
            state.shadowPieces.clear();
            state.outlineColor = 0;
            state.lightCoords = 0x00f000f0;
            final float degrees = rotate ? Math.floorMod(ticks.getAsInt(), 360) : defaultRotation;
            final Quaternionf orientation = new Quaternionf().rotateZ((float) Math.PI).rotateY((float) Math.toRadians(degrees));
            gui.entity(state, scale, new Vector3f(0, Math.max(entity.getBbHeight(), dimension) * 0.5f, 0),
                orientation, new Quaternionf(), left + 6, y + 8, left + 110, y + 112);
        }
        catch (RuntimeException | LinkageError error)
        {
            failed = true;
            System.getLogger("LuxorFirmaCraft").log(System.Logger.Level.WARNING, "Unable to render field guide entity " + title.getString(), error);
            unavailable(gui, left, y);
        }
    }
}

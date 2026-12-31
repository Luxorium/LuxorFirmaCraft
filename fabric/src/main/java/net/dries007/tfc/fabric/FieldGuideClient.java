/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import net.dries007.tfc.fabric.FieldGuideBook.Chapter;

public final class FieldGuideClient extends Screen
{
    private record Location(Chapter chapter, String query, int page) {}

    public static void register()
    {
        FieldGuide.open = () -> Minecraft.getInstance().gui.setScreen(new FieldGuideClient());
    }

    private final FieldGuideBook book;
    private final Deque<Location> history = new ArrayDeque<>();
    private final List<Button> buttons = new ArrayList<>();
    private List<Chapter> contents;
    private Chapter current;
    private String query = "";
    private String anchor;
    private FieldGuidePages article;
    private int page, pageCount;
    private int left, top, span, bottom;
    private Button previous, next;
    private EditBox search;

    private FieldGuideClient()
    {
        super(Component.translatable("tfc.tab.field_guide"));
        book = new FieldGuideBook(minecraft.getResourceManager(), minecraft.getLanguageManager().getSelected(), minecraft.options.keyMappings);
    }

    @Override
    protected void init()
    {
        span = Math.min(460, width - 52);
        left = (width - span) / 2;
        top = Math.max(40, (height - 250) / 2);
        bottom = height - top;
        previous = button(Component.literal("<"), left, bottom + 6, 25, () -> turn(-1));
        next = button(Component.literal(">"), left + span - 25, bottom + 6, 25, () -> turn(1));
        button(Component.translatable(history.isEmpty() ? "gui.done" : "gui.back"), left + 29, bottom + 6, 65, this::back);
        if (!history.isEmpty()) button(Component.translatable("gui.done"), left + span - 94, bottom + 6, 65, this::onClose);

        buttons.clear();
        search = null;
        article = null;
        if (current != null && current.data().has("pages"))
        {
            article = new FieldGuidePages(book, current, font, span, bottom - top - 2);
            pageCount = article.pages.size();
            if (anchor != null) page = article.anchors.getOrDefault(anchor, 0);
            anchor = null;
        }
        else
        {
            final Component hint = Component.translatable("gui.recipebook.search_hint");
            search = addRenderableWidget(new EditBox(font, left + 1, top, span - 2, 18, hint));
            search.setHint(hint);
            search.setValue(query);
            search.setResponder(value -> {
                query = value;
                page = 0;
                filter();
                updatePage();
            });
            final int columns = span >= 390 ? 2 : 1;
            final int rows = Math.max(1, (bottom - top - 23) / 20);
            final int cell = (span + 4) / columns;
            for (int i = 0; i < columns * rows; i++)
            {
                final int index = i;
                buttons.add(button(Component.empty(), left + (i / rows) * cell, top + 23 + (i % rows) * 20, cell - 4,
                    () -> visit(contents.get(page * buttons.size() + index), null)));
            }
            filter();
        }
        updatePage();
    }

    private Button button(Component label, int x, int y, int width, Runnable action)
    {
        return addRenderableWidget(Button.builder(label, button -> action.run()).bounds(x, y, width, 18).build());
    }

    private void filter()
    {
        final String needle = query.strip().toLowerCase(Locale.ROOT);
        contents = current == null && needle.isEmpty() ? book.chapters : book.entries.values().stream()
            .filter(entry -> current == null || entry.category().equals(current.id()))
            .filter(entry -> entry.name().toLowerCase(Locale.ROOT).contains(needle) || entry.id().contains(needle))
            .toList();
        pageCount = Math.max(1, Math.ceilDiv(contents.size(), buttons.size()));
    }

    private void updatePage()
    {
        page = Math.clamp(page, 0, pageCount - 1);
        previous.active = page > 0;
        next.active = page + 1 < pageCount;
        for (int i = 0; i < buttons.size(); i++)
        {
            final Button row = buttons.get(i);
            final int index = page * buttons.size() + i;
            row.setVisible(index < contents.size());
            if (row.isVisible()) row.setMessage(book.format(contents.get(index).name()));
        }
    }

    private void turn(int delta)
    {
        page += delta;
        updatePage();
    }

    private void visit(Chapter target, String section)
    {
        if (target == null) return;
        history.push(new Location(current, query, page));
        current = target;
        page = 0;
        query = "";
        anchor = section;
        rebuildWidgets();
    }

    private void back()
    {
        if (history.isEmpty())
        {
            onClose();
            return;
        }
        final Location state = history.pop();
        current = state.chapter();
        query = state.query();
        page = state.page();
        rebuildWidgets();
    }

    @Override
    public boolean keyPressed(KeyEvent event)
    {
        if (event.isEscape())
        {
            back();
            return true;
        }
        if (search == null || !search.isFocused())
        {
            switch (event.shortcutKey())
            {
                case InputConstants.KEYCODE_PAGEUP, InputConstants.KEYCODE_LEFT -> { turn(-1); return true; }
                case InputConstants.KEYCODE_PAGEDOWN, InputConstants.KEYCODE_RIGHT -> { turn(1); return true; }
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy)
    {
        if (dy != 0) turn(dy > 0 ? -1 : 1);
        return true;
    }

    private String linkAt(double x, double y)
    {
        if (article == null || x < left || y < top) return null;
        final List<FormattedCharSequence> lines = article.pages.get(page).lines();
        final int line = (int) (y - top) / 12;
        if (line >= lines.size()) return null;
        final float[] offset = {left};
        final String[] link = {null};
        lines.get(line).accept((i, style, point) -> {
            offset[0] += font.getSplitter().stringWidth(FormattedCharSequence.codepoint(point, style));
            if (x >= offset[0]) return true;
            link[0] = style.getInsertion();
            return false;
        });
        return link[0];
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick)
    {
        if (event.isRightMouse())
        {
            back();
            return true;
        }
        if (article != null && event.isLeftMouse() && article.pages.get(page).figure() instanceof FieldGuideDiagram diagram)
        {
            final double x = event.x() - (left + span - article.figureSize);
            if (x >= 0 && x < article.figureSize && event.y() >= top && event.y() < top + article.figureSize)
            {
                diagram.step(x < article.figureSize / 2 ? -1 : 1);
                return true;
            }
        }
        final String link = linkAt(event.x(), event.y());
        if (link != null && event.isLeftMouse())
        {
            final String[] target = link.split("#", 2);
            visit(book.entries.get(target[0]), target.length == 1 ? null : target[1]);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gui)
    {
        final int x = left - 13;
        gui.fill(x - 3, top - 34, x + span + 29, bottom + 35, 0xff45301e);
        gui.fill(x, top - 31, x + span + 26, bottom + 32, 0xfff1e5c9);
        gui.fill(x, top - 31, x + span + 26, top - 7, 0xff28483e);
        gui.fill(x, top - 8, x + span + 26, top - 6, 0xffc09c5b);
        final String heading = current == null ? "LuxorFirmaCraft  ·  " + title.getString() : book.format(current.name()).getString();
        gui.centeredText(font, font.getSplitter().plainHeadByWidth(heading, span, net.minecraft.network.chat.Style.EMPTY), width / 2, top - 23, 0xffffefcd);
        final String indicator = article == null && contents.isEmpty() ? "—" : (page + 1) + " / " + pageCount;
        gui.text(font, indicator, (width - font.width(indicator)) / 2, bottom + 11, 0xff45301e, false);
        if (article != null)
        {
            final FieldGuidePages.Page sheet = article.pages.get(page);
            int y = top + 2;
            for (FormattedCharSequence line : sheet.lines())
            {
                gui.text(font, line, left, y, 0xff372719, false);
                y += 12;
            }
            if (sheet.figure() != null) sheet.figure().draw(gui, left + span - article.figureSize, top, article.figureSize);
            final String link = linkAt(gui.mouseX(), gui.mouseY());
            if (link != null)
            {
                final Chapter target = book.entries.get(link.split("#", 2)[0]);
                if (target != null) gui.setTooltipForNextFrame(book.format(target.name()), gui.mouseX(), gui.mouseY());
            }
        }
        super.extractRenderState(gui);
    }
}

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
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.client.gui.GuiPipeline;

import net.dries007.tfc.fabric.FieldGuideBook.Chapter;

public final class FieldGuideClient extends Screen
{
    private record Location(Chapter chapter, String query, int page) {}
    private static FieldGuideBook lookupBook;
    private static net.minecraft.server.packs.resources.ResourceManager lookupResources;
    private static String lookupLanguage;

    static void invalidateLookup() { lookupBook = null; lookupResources = null; lookupLanguage = null; }

    static FieldGuideBook.ItemLink findItem(ItemStack stack)
    {
        if (stack.isEmpty()) return null;
        final Minecraft client = Minecraft.getInstance();
        final String language = client.getLanguageManager().getSelected();
        if (lookupBook == null || lookupResources != client.getResourceManager() || !language.equals(lookupLanguage))
        {
            lookupResources = client.getResourceManager();
            lookupLanguage = language;
            lookupBook = new FieldGuideBook(lookupResources, language, client.options.keyMappings);
        }
        return lookupBook.itemLink(stack);
    }

    static void openItem(FieldGuideBook.ItemLink target)
    {
        final FieldGuideClient screen = new FieldGuideClient();
        screen.current = screen.book.entries.get(target.chapter().id());
        if (screen.current == null) return;
        screen.anchor = "@" + target.page();
        Minecraft.getInstance().gui.setScreen(screen);
    }

    public static void register()
    {
        FieldGuideWorldPreview.register();
        FieldGuideBlockEntityPreview.register();
        FieldGuideWheelPreview.register();
        FieldGuide.open = () -> Minecraft.getInstance().gui.setScreen(new FieldGuideClient());
    }

    private final FieldGuideBook book;
    private final FieldGuideBookmarks bookmarks = new FieldGuideBookmarks();
    private final Deque<Location> history = new ArrayDeque<>();
    private final List<Button> buttons = new ArrayList<>();
    private List<Chapter> contents;
    private Chapter current;
    private String query = "";
    private String anchor;
    private FieldGuidePages article;
    private int page, pageCount;
    private static final int SHEET = 116, STEP = 126, HEIGHT = 144;
    private static final int INK = 0xff292016, LINK = 0xff784422;
    private int left, top;
    private Button previous, next;
    private Button bookmarkButton;
    private EditBox search;

    private FieldGuideClient()
    {
        super(Component.translatable("tfc.tab.field_guide"));
        book = new FieldGuideBook(minecraft.getResourceManager(), minecraft.getLanguageManager().getSelected(), minecraft.options.keyMappings);
    }

    @Override
    protected void init()
    {
        left = (width - 272) / 2 + 15;
        top = (height - 180) / 2 + 18;
        previous = button(Component.literal("<"), left - 4, top + 143, 17, () -> turn(-1));
        next = button(Component.literal(">"), left + STEP + SHEET - 14, top + 143, 17, () -> turn(1));
        final Button settings = button(Component.literal("⚙"), left - 9, top - 12, 15,
            () -> Minecraft.getInstance().gui.setScreen(new SurvivalSettingsScreen(this)));
        settings.setTooltip(Tooltip.create(Component.translatable("tfc.configuration.display")));
        button(Component.translatable(history.isEmpty() ? "gui.done" : "gui.back"), left + 16, top + 143, 43, this::back);
        if (!history.isEmpty()) button(Component.translatable("gui.done"), left + STEP + 58, top + 143, 43, this::onClose);
        bookmarkButton = null;
        if (current != null && current.data().has("pages"))
        {
            bookmarkButton = button(Component.literal("☆"), left + STEP + SHEET - 13, top - 12, 13, () -> {
                bookmarks.toggle(current.id(), page);
                rebuildWidgets();
            });
            bookmarkButton.setTooltip(Tooltip.create(Component.translatable("tfc.fabric.guide.bookmark")));
        }
        final List<FieldGuideBookmarks.Entry> saved = bookmarks.entries();
        for (int i = 0; i < saved.size(); i++)
        {
            final FieldGuideBookmarks.Entry entry = saved.get(i);
            final Chapter target = book.entries.get(entry.chapter());
            if (target == null) continue;
            final Button tab = button(Component.literal(Integer.toString(i + 1)), left + STEP + SHEET + 3, top + 5 + i * 15, 14,
                () -> openBookmark(entry, target));
            tab.setTooltip(Tooltip.create(Component.empty().append(book.format(target.name())).append(" · " + (entry.page() + 1))));
        }
        buttons.clear();
        search = null;
        article = null;
        if (current != null && current.data().has("pages"))
        {
            article = new FieldGuidePages(book, current, font, SHEET, HEIGHT);
            pageCount = Math.ceilDiv(article.pages.size(), 2);
            if (anchor != null)
            {
                if (anchor.startsWith("@"))
                {
                    try { page = article.sourcePages.getOrDefault(Integer.parseInt(anchor.substring(1)), 0) / 2; }
                    catch (NumberFormatException ignored) { page = 0; }
                }
                else page = article.anchors.getOrDefault(anchor, 0) / 2;
            }
            anchor = null;
        }
        else
        {
            final Component hint = Component.translatable("gui.recipebook.search_hint");
            search = addRenderableWidget(new EditBox(font, left + STEP + 3, top + 2, SHEET - 7, 12, hint));
            search.setBordered(false);
            search.setTextColor(INK);
            search.setHint(hint.copy().withColor(0x80684e));
            search.setValue(query);
            search.setResponder(value -> {
                query = value;
                page = 0;
                filter();
                updatePage();
            });
            for (int i = 0; i < 7; i++)
            {
                final int index = i;
                buttons.add(button(Component.empty(), left + STEP, top + 17 + i * 18, SHEET,
                    () -> visit(contents.get(page * buttons.size() + index), null)));
            }
            filter();
        }
        updatePage();
    }

    private Button button(Component label, int x, int y, int width, Runnable action)
    {
        return addRenderableWidget(new BookButton(label, x, y, width, action));
    }

    private final class BookButton extends Button
    {
        private ItemStack icon = ItemStack.EMPTY;
        private Identifier image;

        BookButton(Component label, int x, int y, int width, Runnable action)
        {
            super(x, y, width, width == SHEET ? 18 : 12, label, b -> action.run(), DEFAULT_NARRATION);
        }

        void chapter(Chapter chapter)
        {
            setMessage(book.format(chapter.name()));
            final String key = FieldGuideBook.text(chapter.data(), "icon");
            image = key.endsWith(".png") ? Identifier.tryParse(key) : null;
            icon = image == null ? FieldGuidePages.stack(key) : ItemStack.EMPTY;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor gui)
        {
            final boolean entry = getWidth() == SHEET;
            final boolean hovered = isHovered() || isFocused();
            final int x = getX(), y = getY();
            if (hovered && active) gui.fill(x, y, x + getWidth(), y + getHeight(), 0x33895128);
            final int color = !active ? 0xffa29276 : hovered ? 0xffa13a1b : entry ? INK : LINK;
            final String label = getMessage().getString();
            if (entry)
            {
                if (!icon.isEmpty()) gui.item(icon, x, y + 1);
                else if (image != null) gui.blit(GuiPipeline.TEXTURED, image, x, y + 1, 0, 0, 16, 16, 1, 1, 1, 1);
                else gui.text(font, "◆", x + 4, y + 5, LINK, false);
                final List<FormattedCharSequence> lines = font.split(getMessage(), SHEET - 18);
                if (lines.size() == 2)
                {
                    gui.text(font, lines.getFirst(), x + 18, y, color, false);
                    gui.text(font, lines.getLast(), x + 18, y + 9, color, false);
                }
                else
                {
                    gui.text(font, truncate(label, SHEET - 18), x + 18, y + 5, color, false);
                    if (hovered && lines.size() > 2) gui.setTooltipForNextFrame(getMessage(), gui.mouseX(), gui.mouseY());
                }
            }
            else
            {
                final String name = truncate(label, getWidth());
                gui.text(font, name, x + (getWidth() - font.width(name)) / 2, y + 2, color, false);
            }
        }
    }

    private String truncate(String text, int width)
    {
        return font.width(text) <= width ? text : font.getSplitter().plainHeadByWidth(text, width - font.width("…"), Style.EMPTY) + "…";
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
        if (bookmarkButton != null)
            bookmarkButton.setMessage(Component.literal(bookmarks.contains(current.id(), page) ? "★" : "☆"));
        for (int i = 0; i < buttons.size(); i++)
        {
            final Button row = buttons.get(i);
            final int index = page * buttons.size() + i;
            row.setVisible(index < contents.size());
            if (row.isVisible()) ((BookButton) row).chapter(contents.get(index));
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

    private void openBookmark(FieldGuideBookmarks.Entry entry, Chapter target)
    {
        history.push(new Location(current, query, page));
        current = target;
        query = "";
        anchor = null;
        page = entry.page();
        rebuildWidgets();
    }

    @Override
    public void tick()
    {
        super.tick();
        if (article != null) article.tick();
    }

    @Override
    public boolean keyPressed(KeyEvent event)
    {
        if (event.isEscape())
        {
            back();
            return true;
        }
        final boolean control = event.hasControlDownWithQuirk() || InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
            || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL) || InputConstants.isKeyDown(InputConstants.KEY_LGUI)
            || InputConstants.isKeyDown(InputConstants.KEY_RGUI);
        if (control && (event.shortcutKey() == InputConstants.KEYCODE_B || event.key() == InputConstants.KEY_B) && current != null && article != null)
        {
            bookmarks.toggle(current.id(), page);
            rebuildWidgets();
            return true;
        }
        if (control && (event.shortcutKey() == InputConstants.KEYCODE_F || event.key() == InputConstants.KEY_F))
        {
            if (current != null)
            {
                history.push(new Location(current, query, page));
                current = null;
                query = "";
                page = 0;
                anchor = null;
                rebuildWidgets();
            }
            if (search != null) setFocused(search);
            return true;
        }
        if (search == null || !search.isFocused())
        {
            switch (event.shortcutKey())
            {
                case InputConstants.KEYCODE_PAGEUP, InputConstants.KEYCODE_LEFT -> {
                    if (event.hasAltDown()) back(); else turn(-1);
                    return true;
                }
                case InputConstants.KEYCODE_PAGEDOWN, InputConstants.KEYCODE_RIGHT -> { turn(1); return true; }
                case InputConstants.KEYCODE_HOME -> { page = 0; updatePage(); return true; }
                case InputConstants.KEYCODE_END -> { page = pageCount - 1; updatePage(); return true; }
                case InputConstants.KEYCODE_BACKSPACE -> { back(); return true; }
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

    private FieldGuidePages.Page sheet(int side)
    {
        final int index = page * 2 + side;
        return article == null || index >= article.pages.size() ? null : article.pages.get(index);
    }

    private Style styleAt(double x, double y)
    {
        final int side = x >= left + STEP ? 1 : 0;
        final int origin = left + side * STEP;
        final FieldGuidePages.Page sheet = sheet(side);
        if (sheet == null || x < origin || x >= origin + SHEET || y < top + sheet.textOffset()) return null;
        final int line = (int) (y - top - sheet.textOffset()) / FieldGuidePages.LINE_HEIGHT;
        if (line >= sheet.lines().size()) return null;
        final float[] offset = {origin};
        final Style[] found = {null};
        sheet.lines().get(line).accept((i, style, point) -> {
            offset[0] += font.getSplitter().stringWidth(FormattedCharSequence.codepoint(point, style));
            if (x >= offset[0]) return true;
            found[0] = style;
            return false;
        });
        return found[0];
    }

    private String linkAt(double x, double y)
    {
        final Style style = styleAt(x, y);
        return style == null ? null : style.getInsertion();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick)
    {
        final int tab = (int) Math.floor((event.y() - top - 5) / 15);
        if (event.isRightMouse() && event.x() >= left + STEP + SHEET + 3 && event.x() < left + STEP + SHEET + 17
            && tab >= 0 && tab < bookmarks.entries().size() && event.y() < top + 5 + tab * 15 + 12)
        {
            bookmarks.remove(bookmarks.entries().get(tab));
            rebuildWidgets();
            return true;
        }
        if (event.isRightMouse())
        {
            back();
            return true;
        }
        final int side = event.x() >= left + STEP ? 1 : 0;
        final FieldGuidePages.Page sheet = sheet(side);
        if (sheet != null && event.isLeftMouse() && sheet.figure() instanceof FieldGuideDiagram diagram)
        {
            final double x = event.x() - (left + STEP * side + (SHEET - sheet.figureSize()) / 2);
            if (x >= 0 && x < sheet.figureSize() && event.y() >= top && event.y() < top + sheet.figureSize())
            {
                diagram.click(x, event.y() - top, sheet.figureSize());
                return true;
            }
        }
        if (sheet != null && event.isLeftMouse() && sheet.figure() != null)
        {
            final int origin = left + STEP * side + (SHEET - sheet.figureSize()) / 2;
            final ItemStack item = sheet.figure().itemAt(origin, top, sheet.figureSize(), event.x(), event.y());
            final var target = book.itemLink(item);
            if (target != null)
            {
                visit(target.chapter(), "@" + target.page());
                return true;
            }
        }
        final String link = linkAt(event.x(), event.y());
        if (link != null && event.isLeftMouse())
        {
            if (link.startsWith("https://") || link.startsWith("http://"))
            {
                try { clickUrlAction(minecraft, this, java.net.URI.create(link)); }
                catch (IllegalArgumentException ignored) { }
            }
            else
            {
                final String[] target = link.split("#", 2);
                visit(book.entries.get(target[0].replaceFirst("^tfc:", "")), target.length == 1 ? null : target[1]);
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void binding(GuiGraphicsExtractor gui)
    {
        final int x = left - 15, y = top - 18, mid = x + 136;
        gui.fill(x + 1, y + 3, x + 271, y + 180, 0xff382217);
        gui.fill(x + 3, y + 2, x + 269, y + 178, 0xff743e24);
        gui.fill(x + 5, y + 4, x + 267, y + 176, 0xffac7140);
        for (int side = 0; side < 2; ++side)
        {
            final int start = side == 0 ? x + 7 : mid;
            final int end = side == 0 ? mid : x + 265;
            gui.fill(start, y + 8, end, y + 175, 0xff957343);
            gui.fill(start, y + 7, end, y + 173, 0xffceb689);
            gui.fill(start + 1, y + 5, end - 1, y + 171, 0xffead5aa);
            gui.fill(start + 2, y + 6, end - 2, y + 169, 0xffffefcf);
            gui.fill(start + 3, y + 7, end - 3, y + 168, 0xfff6e7c8);
        }
        for (int i = 6; i >= 0; i--)
        {
            final int alpha = i == 0 ? 92 : 12;
            gui.fill(mid - i - 1, y + 7, mid + i + 1, y + 171, alpha << 24 | 0x6c4522);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gui)
    {
        binding(gui);
        if (article == null)
        {
            final String title = current == null ? Component.translatable("tfc.field_guide.book_name").getString() : book.format(current.name()).getString();
            final Component description = current == null ? Component.translatable("tfc.field_guide.book_landing_text")
                : book.format(FieldGuideBook.text(current.data(), "description"));
            int y = top;
            for (FormattedCharSequence line : font.split(Component.literal(title).withStyle(net.minecraft.ChatFormatting.BOLD), SHEET))
            {
                gui.text(font, line, left + (SHEET - font.width(line)) / 2, y, LINK, false);
                y += 10;
            }
            gui.fill(left + 3, y + 1, left + SHEET - 3, y + 2, 0xffb69766);
            y += 8;
            for (FormattedCharSequence line : font.split(description, SHEET))
            {
                if (y + 9 > top + HEIGHT) break;
                gui.text(font, line, left, y, INK, false);
                y += 9;
            }
            gui.fill(left + STEP, top + 12, left + STEP + SHEET, top + 13, 0xffb69766);
        }
        else
        {
            for (int side = 0; side < 2; side++)
            {
                final FieldGuidePages.Page sheet = sheet(side);
                if (sheet == null) continue;
                final int x = left + STEP * side;
                if (sheet.figure() != null) sheet.figure().draw(gui,
                    sheet.figure() instanceof FieldGuideTable ? x : x + (SHEET - sheet.figureSize()) / 2, top, sheet.figureSize());
                int y = top + sheet.textOffset();
                for (FormattedCharSequence line : sheet.lines())
                {
                    gui.text(font, line, x, y, INK, false);
                    y += FieldGuidePages.LINE_HEIGHT;
                }
            }
            final Style hoveredStyle = styleAt(gui.mouseX(), gui.mouseY());
            final String link = hoveredStyle == null ? null : hoveredStyle.getInsertion();
            if (hoveredStyle != null && hoveredStyle.getHoverEvent() instanceof net.minecraft.network.chat.HoverEvent.ShowText tooltip)
                gui.setTooltipForNextFrame(tooltip.value(), gui.mouseX(), gui.mouseY());
            else if (link != null)
            {
                final Chapter target = book.entries.get(link.split("#", 2)[0].replaceFirst("^tfc:", ""));
                if (target != null) gui.setTooltipForNextFrame(book.format(target.name()), gui.mouseX(), gui.mouseY());
                else if (link.startsWith("https://") || link.startsWith("http://"))
                    gui.setTooltipForNextFrame(Component.literal(link), gui.mouseX(), gui.mouseY());
            }
        }
        final String indicator = contents != null && article == null && contents.isEmpty() ? "—" : (page + 1) + " / " + pageCount;
        gui.text(font, indicator, left + 84 - font.width(indicator) / 2, top + 145, LINK, false);
        super.extractRenderState(gui);
    }
}

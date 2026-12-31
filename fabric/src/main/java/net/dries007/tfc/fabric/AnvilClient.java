/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

final class AnvilClient extends AbstractContainerScreen<AnvilMenu>
{
    private static final Identifier TEXTURE = LFC.id("textures/gui/anvil.png");
    static void register()
    {
        MenuScreens.ScreenConstructor<AnvilMenu, AnvilClient> screen = AnvilClient::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("anvil"), screen);
        ItemTooltipCallback.EVENT.register((stack, context, flag, tooltip) -> {
            AnvilWorking work = stack.get(AnvilWorking.TYPE);
            if (work != null && work.steps().total() > 0) tooltip.add(Component.translatable("tfc.tooltip.anvil_has_been_worked"));
        });
    }
    private AnvilClient(AnvilMenu menu, Inventory inventory, Component title)
    {
        super(menu, inventory, title, 176, 207);
        inventoryLabelY = 113;
    }
    @Override protected void init()
    {
        super.init();
        for (AnvilStep step : AnvilStep.VALUES) addRenderableWidget(new StepButton(step));
        addRenderableWidget(Button.builder(Component.literal("<"), b -> press(8)).bounds(leftPos + 136, topPos + 55, 10, 18)
            .tooltip(Component.translatable("tfc.tooltip.anvil_plan")).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> press(9)).bounds(leftPos + 146, topPos + 55, 10, 18)
            .tooltip(Component.translatable("tfc.tooltip.anvil_plan")).build());
        addRenderableWidget(new WeldButton());
    }
    private void press(int id) { if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id); }
    @Override public void extractBackground(GuiGraphicsExtractor graphics)
    {
        super.extractBackground(graphics);
        graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
        if (menu.data.get(1) >= 0)
        {
            graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 11 + Math.clamp(menu.data.get(0), 0, 150), topPos + 104, 176, 0, 5, 5, 256, 256);
            graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 11 + Math.clamp(menu.data.get(1), 0, 150), topPos + 98, 181, 0, 5, 5, 256, 256);
        }
        for (int i = 0; i < 3; i++)
        {
            int ruleId = menu.data.get(7 + i) - 1;
            if (ruleId >= 0 && ruleId < AnvilRule.VALUES.length)
            {
                AnvilRule rule = AnvilRule.VALUES[ruleId];
                int x = leftPos + 61 + 19 * i;
                graphics.blit(GuiPipeline.TEXTURED, TEXTURE, x, topPos + 13, rule.iconX(), rule.iconY() - 16, 16, 16, 256, 256);
                AnvilStep a = recent(0), b = recent(1), c = recent(2);
                graphics.text(font, rule.matches(a, b, c) ? "+" : "-", x + 5, topPos + 27, rule.matches(a, b, c) ? 0xff18802d : 0xffba4120, false);
            }
            AnvilStep step = step(menu.data.get(4 + i));
            if (step != null) graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 99 - 19 * i, topPos + 34, step.iconX(), step.iconY() - 16, 16, 16, 256, 256);
        }
    }
    private static AnvilStep step(int id) { return id <= 0 ? null : AnvilStep.valueOf(id - 1); }
    private AnvilStep recent(int offset)
    {
        for (int i = 2; i >= 0; i--)
        {
            AnvilStep step = step(menu.data.get(4 + i));
            if (step != null && offset-- == 0) return step;
        }
        return null;
    }
    @Override protected void extractLabels(GuiGraphicsExtractor graphics)
    {
        super.extractLabels(graphics);
        if (menu.data.get(3) > 0) graphics.text(font, menu.data.get(2) + "/" + menu.data.get(3), 119, 42, 0xff534839, false);
    }
    @Override public void extractContents(GuiGraphicsExtractor graphics)
    {
        super.extractContents(graphics);
        int x = graphics.mouseX() - leftPos, y = graphics.mouseY() - topPos;
        if (y >= 13 && y < 29)
        {
            for (int i = 0; i < 3; i++)
            {
                int ruleId = menu.data.get(7 + i) - 1;
                if (x >= 61 + 19 * i && x < 77 + 19 * i && ruleId >= 0 && ruleId < AnvilRule.VALUES.length)
                    graphics.setTooltipForNextFrame(font, AnvilRule.VALUES[ruleId].getDescriptionId(), graphics.mouseX(), graphics.mouseY());
            }
        }
    }
    private final class StepButton extends Button
    {
        private final AnvilStep step;
        StepButton(AnvilStep step)
        {
            super(leftPos + step.buttonX(), topPos + step.buttonY(), 16, 16, Component.translatable("tfc.enum.forgestep." + step.getSerializedName()), b -> press(step.ordinal()), DEFAULT_NARRATION);
            this.step = step;
            setTooltip(Tooltip.create(getMessage()));
        }
        @Override protected void extractContents(GuiGraphicsExtractor graphics)
        {
            graphics.blit(GuiPipeline.TEXTURED, TEXTURE, getX(), getY(), step.iconX(), step.iconY(), 16, 16, 256, 256);
            if (isHovered() || isFocused()) graphics.setTooltipForNextFrame(getMessage(), graphics.mouseX(), graphics.mouseY());
        }
    }
    private final class WeldButton extends Button
    {
        WeldButton()
        {
            super(leftPos + 21, topPos + 56, 18, 18, Component.translatable("tfc.tooltip.anvil_weld"), b -> press(10), DEFAULT_NARRATION);
            setTooltip(Tooltip.create(getMessage()));
        }
        @Override protected void extractContents(GuiGraphicsExtractor graphics)
        {
            graphics.blit(GuiPipeline.TEXTURED, TEXTURE, getX(), getY(), 218, 0, 18, 18, 256, 256);
            graphics.blit(GuiPipeline.TEXTURED, TEXTURE, getX() + 1, getY() + 1, 236, 16, 16, 16, 256, 256);
            if (isHovered() || isFocused()) graphics.setTooltipForNextFrame(getMessage(), graphics.mouseX(), graphics.mouseY());
        }
    }
}

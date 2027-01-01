/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;

import net.dries007.tfc.fabric.config.TFCConfig;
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
    private static final Identifier PLANS = LFC.id("textures/gui/anvil_plan.png");
    private static final int PER_PAGE = 18;
    private static final Component PLAN_TITLE = Component.translatable("tfc.tooltip.anvil_plan");
    private int planPage = -1;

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
        if (planPage >= 0)
        {
            initPlans();
            return;
        }
        addRenderableWidget(new PlanButton());
        for (AnvilStep step : AnvilStep.VALUES) addRenderableWidget(new StepButton(step));
        addRenderableWidget(Button.builder(Component.literal("<"), b -> press(8)).bounds(leftPos + 136, topPos + 55, 10, 18)
            .tooltip(Component.translatable("tfc.tooltip.anvil_plan")).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> press(9)).bounds(leftPos + 146, topPos + 55, 10, 18)
            .tooltip(Component.translatable("tfc.tooltip.anvil_plan")).build());
        addRenderableWidget(new WeldButton());
    }
    @Override protected void updateSlotWidgets()
    {
        final List<SlotWidget> slots = new ArrayList<>();
        for (var slot : menu.slots)
        {
            if (slot.index == AnvilMenu.PREVIEW || (planPage >= 0 && slot.index < AnvilMenu.PLAYER_START)) continue;
            slots.add(new SlotWidget(slot, minecraft, imageWidth, leftPos, topPos, SlotWidget.defaultTooltip(minecraft)));
        }
        setSlotWidgets(slots);
    }

    private void showPage(int page)
    {
        planPage = page;
        rebuildWidgets();
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick)
    {
        final int previous = planPage;
        final boolean handled = super.mouseClicked(event, doubleClick);
        // The input handler focuses the old button after its action rebuilds the page.
        if (previous != planPage) clearFocus();
        return handled;
    }

    @Override public void onClose()
    {
        if (planPage >= 0) showPage(-1);
        else super.onClose();
    }

    private void initPlans()
    {
        final var level = minecraft.level;
        final var plans = new ArrayList<RecipeHolder<AnvilRecipe>>();
        if (level != null)
        {
            final var input = new AnvilRecipe.Input(menu.getSlot(AnvilData.MAIN).getItem(), menu.tier(level), 0);
            for (var holder : level.recipeAccess().getSynchronizedRecipes().recipes())
                if (holder.value() instanceof AnvilRecipe recipe && recipe.matches(input, level))
                    plans.add(new RecipeHolder<>(holder.id(), recipe));
        }
        plans.sort(Comparator.comparing(r -> r.id().identifier().toString()));
        planPage = Math.min(planPage, Math.max(0, (plans.size() - 1) / PER_PAGE));
        final int start = planPage * PER_PAGE;
        for (int i = 0; i < PER_PAGE && start + i < plans.size(); i++)
            addRenderableWidget(new ChoiceButton(i, plans.get(start + i)));
        if (start > 0)
            addRenderableWidget(Button.builder(Component.literal("<"), b -> showPage(planPage - 1)).bounds(leftPos + 7, topPos + 96, 18, 16).build());
        if (start + PER_PAGE < plans.size())
            addRenderableWidget(Button.builder(Component.literal(">"), b -> showPage(planPage + 1)).bounds(leftPos + 151, topPos + 96, 18, 16).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, b -> showPage(-1)).bounds(leftPos + 54, topPos + 96, 68, 16).build());
    }

    private void press(int id) { if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id); }
    @Override public void extractBackground(GuiGraphicsExtractor graphics)
    {
        super.extractBackground(graphics);
        if (planPage >= 0)
        {
            graphics.blit(GuiPipeline.TEXTURED, PLANS, leftPos, topPos + 41, 0, 0, imageWidth, 166, 256, 256);
            return;
        }
        graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
        if (menu.data.get(1) >= 0)
        {
            graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 11 + Math.clamp(menu.data.get(0), 0, 150), topPos + 104, 176, 0, 5, 5, 256, 256);
            final int target = Math.clamp(menu.data.get(1), 0, AnvilStep.LIMIT);
            final int range = TFCConfig.CLIENT_SERVER.anvilAcceptableWorkRange.get();
            if (range < 2)
                graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 11 + target, topPos + 98, 181, 0, 5, 5, 256, 256);
            else
            {
                final int left = Math.max(0, target - range);
                final int right = Math.min(145, target + range);
                graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 11 + left, topPos + 96, 176, 7, 5, 7, 256, 256);
                graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 11 + right, topPos + 96, 186, 7, 5, 7, 256, 256);
                for (int i = left + 2; i < right - 1; i++)
                    graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 15 + i, topPos + 94, 192, 5, 1, 5, 256, 256);
                if (range > 2)
                    graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 13 + (left + right) / 2, topPos + 94, 181, 5, 5, 5, 256, 256);
            }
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
        if (planPage >= 0)
        {
            graphics.text(font, PLAN_TITLE, titleLabelX, 47, 0xff404040, false);
            graphics.text(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xff404040, false);
            return;
        }
        super.extractLabels(graphics);
        if (menu.data.get(3) > 0)
        {
            final String count = menu.data.get(2) + "/" + menu.data.get(3);
            graphics.text(font, count, 146 - font.width(count) / 2, 42, 0xff534839, false);
        }
    }
    @Override public void extractContents(GuiGraphicsExtractor graphics)
    {
        super.extractContents(graphics);
        if (planPage >= 0) return;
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
    private final class PlanButton extends Button
    {
        PlanButton()
        {
            super(leftPos + 137, topPos + 19, 18, 18, PLAN_TITLE, b -> {
                if (menu.data.get(3) > 0 && menu.getCarried().isEmpty()) showPage(Math.max(0, menu.data.get(2) - 1) / PER_PAGE);
            }, DEFAULT_NARRATION);
            setTooltip(Tooltip.create(PLAN_TITLE));
        }

        @Override protected void extractContents(GuiGraphicsExtractor graphics)
        {
            final ItemStack result = menu.getSlot(AnvilMenu.PREVIEW).getItem();
            graphics.blit(GuiPipeline.TEXTURED, TEXTURE, getX(), getY(), 218, menu.data.get(3) > 0 ? 0 : 18, 18, 18, 256, 256);
            if (result.isEmpty())
                graphics.blit(GuiPipeline.TEXTURED, TEXTURE, getX() + 1, getY() + 1, 236, 0, 16, 16, 256, 256);
            else drawResult(graphics, result, getX(), getY());
            if (isHovered() || isFocused())
                graphics.setTooltipForNextFrame(font, result.isEmpty() ? PLAN_TITLE : result.getHoverName(), graphics.mouseX(), graphics.mouseY());
        }
    }

    private void drawResult(GuiGraphicsExtractor graphics, ItemStack result, int x, int y)
    {
        graphics.item(result, x + 1, y + 1);
        graphics.itemDecorations(font, result, x + 1, y + 1);
    }

    private final class ChoiceButton extends Button
    {
        private final ItemStack result;

        ChoiceButton(int index, RecipeHolder<AnvilRecipe> plan)
        {
            super(leftPos + 7 + index % 9 * 18, topPos + 58 + index / 9 * 18, 18, 18, plan.value().result().create().getHoverName(), b -> {
                ClientPlayNetworking.send(new AnvilPlan(menu.containerId, plan.id().identifier()));
                showPage(-1);
            }, DEFAULT_NARRATION);
            result = plan.value().result().create();
            setTooltip(Tooltip.create(getMessage()));
        }

        @Override protected void extractContents(GuiGraphicsExtractor graphics)
        {
            graphics.blit(GuiPipeline.TEXTURED, PLANS, getX(), getY(), 176, 0, 18, 18, 256, 256);
            if (isHovered() || isFocused()) graphics.fill(getX() + 1, getY() + 1, getX() + 17, getY() + 17, 0x80ffffff);
            drawResult(graphics, result, getX(), getY());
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

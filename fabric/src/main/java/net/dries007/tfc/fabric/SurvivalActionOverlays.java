/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Contextual feedback for the tools that act on farmland and hot glass. */
final class SurvivalActionOverlays
{
    static void register()
    {
        HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, LFC.id("action_overlays"), SurvivalActionOverlays::draw);
    }

    private static void draw(GuiGraphicsExtractor gui)
    {
        final Minecraft mc = Minecraft.getInstance();
        final Player player = mc.player;
        if (player == null || mc.level == null || mc.gui.screen() != null || mc.gui.hud.isHidden() || player.isSpectator()) return;
        final BlockHitResult hit = mc.hitResult instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK ? b : null;
        final List<Component> lines = new ArrayList<>();
        if ((player.getMainHandItem().is(ItemTags.HOES) || player.getOffhandItem().is(ItemTags.HOES)) && hit != null
            && (!SurvivalHudConfig.hoeShiftOnly || player.isShiftKeyDown()))
            farmland(mc, hit.getBlockPos(), lines);
        final ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
        if (main.getItem() instanceof BlowpipeItem) glass(mc, player, main, off, hit, lines);
        else if (off.getItem() instanceof BlowpipeItem) glass(mc, player, off, main, hit, lines);
        if (hit != null) crate(mc, hit.getBlockPos(), lines);
        int y = gui.guiHeight() / 2 + 8;
        for (Component line : lines)
        {
            gui.text(mc.font, line, gui.guiWidth() / 2 + 3 - mc.font.width(line) / 2, y, 0xffcccccc, true);
            y += 12;
        }
    }

    private static void farmland(Minecraft mc, BlockPos pos, List<Component> lines)
    {
        final var level = mc.level;
        if (level.getBlockEntity(pos) instanceof Composter.Data composter)
        {
            lines.add(Component.translatable("tfc.composter.green_items", composter.green()).withStyle(ChatFormatting.GREEN));
            lines.add(Component.translatable("tfc.composter.brown_items", composter.brown()).withStyle(ChatFormatting.GOLD));
            return;
        }
        final boolean crop = level.getBlockState(pos).getBlock() instanceof CropPlant;
        SoilFarmlandData soil = level.getBlockEntity(pos) instanceof SoilFarmlandData s ? s : null;
        if (soil == null && crop && level.getBlockEntity(pos.below()) instanceof SoilFarmlandData s) soil = s;
        if (soil == null && crop && level.getBlockEntity(pos.below(2)) instanceof SoilFarmlandData s) soil = s;
        if (soil == null) return;
        lines.add(Component.translatable("tfc.tooltip.farmland.hydration_simple", soil.hydration()));
        lines.add(Component.translatable("tfc.tooltip.farmland.nutrients",
            percent(soil.nutrient(SoilFarmlandData.Nutrient.NITROGEN)),
            percent(soil.nutrient(SoilFarmlandData.Nutrient.PHOSPHORUS)),
            percent(soil.nutrient(SoilFarmlandData.Nutrient.POTASSIUM))));
        if (level.getBlockEntity(pos) instanceof CropData data && data.growth() >= 1f)
            lines.add(Component.translatable("tfc.tooltip.farmland.mature"));
    }

    private static void crate(Minecraft mc, BlockPos pos, List<Component> lines)
    {
        if (!(mc.level.getBlockEntity(pos) instanceof WoodCrate.Data crate) || crate.blocked()) return;
        ItemStack contained = ItemStack.EMPTY;
        int total = 0;
        for (ItemStack stack : crate.inventory.getItems())
        {
            if (!stack.isEmpty())
            {
                if (contained.isEmpty()) contained = stack;
                total += stack.getCount();
            }
        }
        if (contained.isEmpty()) lines.add(Component.translatable("tfc.tooltip.crate.empty"));
        else lines.add(Component.literal(total + " x ").append(contained.getHoverName())
            .append(" (" + total * 100 / (36 * contained.getMaxStackSize()) + "%)"));
    }

    private static String percent(float v) { return String.format(Locale.ROOT, "%.2f", v * 100f); }

    private static void glass(Minecraft mc, Player player, ItemStack held, ItemStack other, BlockHitResult hit, List<Component> lines)
    {
        if (player.getCooldowns().isOnCooldown(held))
        {
            lines.add(Component.translatable("glass.tfc.complete"));
            return;
        }
        String op = null;
        if (hit != null)
        {
            final BlockPos center = hit.getBlockPos().relative(hit.getDirection());
            if (GlassPour.validBasin(mc.level, center)) op = "basin_pour";
            else if (hit.getDirection() == Direction.UP && mc.level.getBlockState(hit.getBlockPos()).is(GlassPour.TABLE)
                && mc.level.getBlockState(center).isAir()) op = "table_pour";
        }
        if (op == null)
        {
            if (other.isEmpty()) op = player.getLookAngle().y() < -0.95 ? "stretch" : "blow";
            else if (other.is(LFC.item("wool_cloth"))) op = "roll";
            else if (other.is(LFC.item("jacks"))) op = "pinch";
            else if (other.is(LFC.item("paddle"))) op = "flatten";
            else if (other.is(LFC.item("gem_saw"))) op = "saw";
        }
        if (op == null) return;
        final HeatComponent heat = held.get(HeatComponent.TYPE);
        final long tick = CalendarSystem.snapshot(player).map(s -> s.playerTicks()).orElse(0L);
        final float t = heat == null ? 0 : heat.temperature(held, tick);
        final ChatFormatting color = t < 480 ? ChatFormatting.GRAY : t < 730 ? ChatFormatting.DARK_RED : t < 930 ? ChatFormatting.RED :
            t < 1100 ? ChatFormatting.GOLD : t < 1400 ? ChatFormatting.YELLOW : ChatFormatting.WHITE;
        final var line = Component.translatable("glass_operation.tfc." + op).withStyle(t > 0 ? color : ChatFormatting.WHITE);
        if (player.isUsingItem() && player.getUseItem() == held)
            line.append(" " + "|".repeat(Math.clamp((40 - player.getUseItemRemainingTicks()) / 8 + 1, 0, 5)));
        lines.add(line);
    }
}

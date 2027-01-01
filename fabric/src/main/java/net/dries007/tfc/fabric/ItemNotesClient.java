/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.List;
import java.util.Locale;
import com.mojang.blaze3d.platform.InputConstants;
import net.dries007.tfc.fabric.util.climate.ClimateRange;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

/** Tooltip lines about planting, hatching and glass tools. */
final class ItemNotesClient
{
    /** @param shift whether the player holds Shift, which reveals the plant details */
    static void add(ItemStack stack, List<Component> lines, boolean shift, int daysInMonth)
    {
        final NestEgg egg = stack.get(NestEgg.TYPE);
        final var player = Minecraft.getInstance().player;
        if (egg != null && egg.fertilized() && player != null)
        {
            final long left = egg.hatchDay() - CalendarSystem.clientDate(player).map(CalendarDate::totalDays).orElse(0L);
            lines.add(Component.translatable("tfc.tooltip.fertilized"));
            lines.add(left > 0 ? Component.translatable("tfc.tooltip.egg_hatch", left) : Component.translatable("tfc.tooltip.egg_hatch_today"));
        }
        final String tool = stack.is(LFC.item("jacks")) ? "pinch" : stack.is(LFC.item("paddle")) ? "flatten" : stack.is(LFC.item("wool_cloth")) ? "roll" : stack.is(LFC.item("gem_saw")) ? "saw" : null;
        if (tool != null) lines.add(Component.translatable("tfc.tooltip.glass.tool_description", Component.translatable("glass_operation.tfc." + tool)));
        if (stack.getItem() instanceof BlockItem item) plant(item, lines, shift, daysInMonth);
    }

    private static void plant(BlockItem item, List<Component> lines, boolean shift, int daysInMonth)
    {
        final String path = BuiltInRegistries.BLOCK.getKey(item.getBlock()).getPath();
        final CropPlant crop = item.getBlock() instanceof CropPlant plant ? plant : null;
        final String climateId, season;
        final long growth;
        if (crop != null) { climateId = path; season = null; growth = -1; }
        else if (item.getBlock() instanceof Sapling sapling) { climateId = null; season = null; growth = TFCConfig.CLIENT_SERVER.saplingTicks(sapling.wood); }
        else if (path.startsWith("plant/") && path.endsWith("_bush") && BerryPlants.isBush(path.substring(6, path.length() - 5)))
        {
            climateId = path; growth = -1;
            season = BerryPlants.months(path.substring(6, path.length() - 5));
        }
        else if (path.startsWith("plant/") && path.endsWith("_sapling") && BerryPlants.isTree(path.substring(6, path.length() - 8)))
        {
            final String name = path.substring(6, path.length() - 8);
            climateId = "plant/" + name + "_tree"; season = BerryPlants.months(name);
            growth = TFCConfig.CLIENT_SERVER.fruitSaplingTicks(name);
        }
        else return;
        if (!shift)
        {
            lines.add(Component.translatable("tfc.tooltip.plantable.hold_shift").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return;
        }
        boolean written = false;
        final ClimateRange range = climateId == null ? null : ClimateRange.MANAGER.get(LFC.id(climateId));
        if (range != null)
        {
            lines.add(Component.translatable("tfc.tooltip.plantable.climate").withStyle(ChatFormatting.GRAY));
            lines.add(indent(Component.translatable("tfc.tooltip.plantable.climate.temperature_range", SurvivalInventoryTabs.temperature(range.minTemperature()), SurvivalInventoryTabs.temperature(range.maxTemperature()))));
            lines.add(indent(Component.translatable("tfc.tooltip.plantable.climate.hydration", range.minHydration(), range.maxHydration())));
            written = true;
        }
        if (crop != null)
        {
            final Crops.Definition def = crop.def;
            final boolean consumes = def.n() > 0 || def.p() > 0 || def.k() > 0;
            if (written) lines.add(Component.empty());
            lines.add(Component.translatable("tfc.tooltip.plantable.nutrients").withStyle(ChatFormatting.GRAY));
            lines.add(indent(Component.translatable("tfc.tooltip.fertilizer.nitrogen", amount(def.n(), consumes))));
            lines.add(indent(Component.translatable("tfc.tooltip.fertilizer.phosphorus", amount(def.p(), consumes))));
            lines.add(indent(Component.translatable("tfc.tooltip.fertilizer.potassium", amount(def.k(), consumes))));
            written = true;
        }
        if (growth <= 0 && season == null) return;
        if (written) lines.add(Component.empty());
        lines.add(Component.translatable("tfc.tooltip.plantable.lifecycle").withStyle(ChatFormatting.GRAY));
        if (growth > 0)
            lines.add(indent(Component.translatable("tfc.tooltip.plantable.lifecycle.growth_speed").withStyle(ChatFormatting.GREEN).append(" ")
                .append(SurvivalClient.timeDelta(growth, daysInMonth).copy().withStyle(ChatFormatting.WHITE))));
        if (season == null) return;
        month(lines, season, 'h', "healthy", 0x6ab553);
        month(lines, season, 'r', "fruiting", 0xa217ff);
    }

    /** Finds the first month of a stage, reading back from the end of the year as upstream does. */
    private static void month(List<Component> lines, String season, char stage, String key, int color)
    {
        int found = -1;
        for (int i = 11; i > 0; i--) if (season.charAt(i) == stage && (found == -1 || i + 1 == found)) found = i;
        if (found == -1) return;
        final String name = java.time.Month.of(found + 1).name().toLowerCase(Locale.ROOT);
        lines.add(indent(Component.translatable("tfc.tooltip.plantable.lifecycle." + key).withColor(color).append(" ")
            .append(Component.translatable("tfc.enum.season." + name).withStyle(ChatFormatting.WHITE))));
    }

    private static Component indent(Component line) { return Component.literal(" ").append(line); }

    private static String amount(float value, boolean consumes)
    {
        // Plants that only restore nutrients give back 30% of their listed value.
        return value < 0 ? String.format(Locale.ROOT, "+%.0f", -value * (consumes ? 100 : 30)) : String.format(Locale.ROOT, "%.0f", value * 100);
    }

    static boolean shift() { return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT); }
    private ItemNotesClient() {}
}

/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemLore;

/** The fixed description line which rocks, bricks and glass carry by default. */
final class ItemLines
{
    static Item.Properties describe(String path, Item.Properties properties)
    {
        final MutableComponent line = line(path);
        return line == null ? properties : properties.component(DataComponents.LORE, new ItemLore(List.of(line.withStyle(ChatFormatting.ITALIC))));
    }

    private static MutableComponent line(String path)
    {
        if (path.endsWith("_glass_batch") || path.endsWith("_glass_bottle"))
        {
            final String glass = path.substring(0, path.indexOf('_'));
            return switch (glass)
            {
                case "silica" -> glass(glass, ChatFormatting.AQUA);
                case "hematitic" -> glass(glass, ChatFormatting.RED);
                case "olivine" -> glass(glass, ChatFormatting.GREEN);
                case "volcanic" -> glass(glass, ChatFormatting.DARK_PURPLE);
                default -> null;
            };
        }
        if (!path.startsWith("rock/") && !path.startsWith("brick/")) return null;
        final String category = switch (path.substring(path.lastIndexOf('/') + 1).replaceFirst("_(slab|stairs|wall)$", ""))
        {
            case "granite" -> "felsic_igneous_intrusive";
            case "diorite" -> "intermediate_igneous_intrusive";
            case "gabbro" -> "mafic_igneous_intrusive";
            case "shale", "claystone", "limestone", "conglomerate", "dolomite", "chert", "chalk", "tuff" -> "sedimentary";
            case "rhyolite" -> "felsic_igneous_extrusive";
            case "basalt" -> "mafic_igneous_extrusive";
            case "andesite", "dacite" -> "intermediate_igneous_extrusive";
            case "quartzite", "slate", "phyllite", "schist", "gneiss", "marble" -> "metamorphic";
            default -> null;
        };
        return category == null ? null : Component.translatable("tfc.enum.rockdisplaycategory." + category).withStyle(ChatFormatting.GRAY);
    }

    private static MutableComponent glass(String name, ChatFormatting color) { return Component.translatable("tfc.tooltip.glass." + name).withStyle(color); }
    private ItemLines() {}
}

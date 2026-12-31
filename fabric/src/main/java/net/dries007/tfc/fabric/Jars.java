/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemLore;

/** Original sealed, unsealed and extracted fruit preserves. */
final class Jars
{
    static final List<String> FRUITS = List.of("blackberry", "blueberry", "bunchberry", "cloudberry", "cranberry", "elderberry", "gooseberry", "raspberry", "snowberry", "strawberry", "wintergreen_berry", "banana", "cherry", "green_apple", "lemon", "olive", "orange", "peach", "plum", "red_apple", "melon_slice", "peanut");
    private static ItemLore lore(String key) { return new ItemLore(List.of(Component.translatable(key).withStyle(ChatFormatting.GRAY,ChatFormatting.ITALIC))); }
    static void register()
    {
        final Item empty=LFC.item("empty_jar");
        LFC.item("jar_lid",Item::new);
        LFC.item("empty_jar_with_lid",Item::new);
        final ItemLore sealed=lore("tfc.tooltip.sealed"), unsealed=lore("tfc.tooltip.unsealed");
        for(String fruit:FRUITS)
        {
            LFC.item("jar/"+fruit,p -> new Item(p.component(DataComponents.LORE,sealed)));
            LFC.item("jar/"+fruit+"_unsealed",p -> new Item(p.component(DataComponents.LORE,unsealed).craftRemainder(empty)));
            LFC.item(fruit+"_jam",Item::new);
        }
    }
    private Jars() {}
}

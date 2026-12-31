/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Upstream glass-working powder item to operation IDs. */
final class GlassPowder
{
    private static final Map<String,String> OPERATIONS = Map.ofEntries(
        Map.entry("amethyst", "amethyst"), Map.entry("soda_ash", "soda_ash"), Map.entry("sulfur", "sulfur"),
        Map.entry("hematite", "iron"), Map.entry("limonite", "iron"), Map.entry("magnetite", "iron"),
        Map.entry("ruby", "ruby"), Map.entry("lapis_lazuli", "lapis_lazuli"), Map.entry("pyrite", "pyrite"),
        Map.entry("sapphire", "sapphire"), Map.entry("native_gold", "gold"), Map.entry("graphite", "graphite"),
        Map.entry("native_copper", "copper"), Map.entry("malachite", "copper"), Map.entry("tetrahedrite", "copper"),
        Map.entry("garnierite", "nickel"), Map.entry("cassiterite", "tin"), Map.entry("native_silver", "silver"));
    static Identifier operation(ItemStack stack)
    {
        if (stack.isEmpty()) return null;
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!id.getNamespace().equals("tfc") || !id.getPath().startsWith("powder/")) return null;
        String result = OPERATIONS.get(id.getPath().substring("powder/".length()));
        return result == null ? null : LFC.id(result);
    }
    static java.util.List<ItemStack> items(Identifier operation)
    {
        return OPERATIONS.entrySet().stream().filter(entry -> LFC.id(entry.getValue()).equals(operation)).map(java.util.Map.Entry::getKey).sorted()
            .map(name -> new ItemStack(BuiltInRegistries.ITEM.getValue(LFC.id("powder/" + name)))).toList();
    }

    private GlassPowder() {}
}

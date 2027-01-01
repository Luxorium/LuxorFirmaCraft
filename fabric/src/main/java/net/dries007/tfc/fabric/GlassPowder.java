/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Upstream glass-working powder item to operation IDs. */
final class GlassPowder
{
    static Identifier operation(ItemStack stack)
    {
        GlassOperation operation = GlassOperation.forItem(stack, GlassOperation.Kind.POWDER);
        return operation == null ? null : operation.id();
    }
    static java.util.List<ItemStack> items(Identifier id)
    {
        GlassOperation operation = GlassOperation.byId(id);
        if (operation == null || operation.kind() != GlassOperation.Kind.POWDER) return java.util.List.of();
        return operation.itemIds().stream().map(BuiltInRegistries.ITEM::getOptional).flatMap(java.util.Optional::stream).map(ItemStack::new).toList();
    }

    private GlassPowder() {}
}

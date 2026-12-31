/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Original tfc:bowl component, which stores the bowl returned from a meal. */
record RecipeBowl(ItemStack stack)
{
    static final DataComponentType<RecipeBowl> TYPE = DataComponentType.<RecipeBowl>builder()
        .persistent(ItemStack.CODEC.xmap(RecipeBowl::new, RecipeBowl::stack))
        .networkSynchronized(ItemStack.STREAM_CODEC.map(RecipeBowl::new, RecipeBowl::stack)).build();

    static void register()
    {
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Identifier.fromNamespaceAndPath("tfc", "bowl"), TYPE);
    }
    static ItemStack get(ItemStack input)
    {
        RecipeBowl bowl = input.get(TYPE);
        return bowl == null ? new ItemStack(Items.BOWL) : bowl.stack.copy();
    }
    @Override public boolean equals(Object other) { return other instanceof RecipeBowl bowl && ItemStack.matches(stack, bowl.stack); }
    @Override public int hashCode() { return ItemStack.hashItemAndComponents(stack); }
}

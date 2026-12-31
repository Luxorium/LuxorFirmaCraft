/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.serialization.Codec;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

final class FishingBait
{
    record Contents(ItemStack stack)
    {
        static final Codec<Contents> CODEC = ItemStack.CODEC.xmap(Contents::new, Contents::stack);
        static final StreamCodec<RegistryFriendlyByteBuf, Contents> STREAM = ItemStack.STREAM_CODEC.map(Contents::new, Contents::stack);
        Contents { stack = stack.copy(); }
        @Override public boolean equals(Object other) { return other instanceof Contents c && ItemStack.matches(stack,c.stack); }
        @Override public int hashCode() { return ItemStack.hashItemAndComponents(stack); }
    }
    static final DataComponentType<Contents> TYPE = DataComponentType.<Contents>builder().persistent(Contents.CODEC).networkSynchronized(Contents.STREAM).build();
    static final TagKey<Item> SMALL = TagKey.create(Registries.ITEM,LFC.id("small_fishing_bait"));
    static final TagKey<Item> LARGE = TagKey.create(Registries.ITEM,LFC.id("large_fishing_bait"));
    static final TagKey<Item> HOLDS_SMALL = TagKey.create(Registries.ITEM,LFC.id("holds_small_fishing_bait"));
    static final TagKey<Item> HOLDS_LARGE = TagKey.create(Registries.ITEM,LFC.id("holds_large_fishing_bait"));
    static void register() { Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,LFC.id("bait"),TYPE); }
    static ItemStack get(ItemStack rod) { Contents value=rod.get(TYPE); return value==null ? ItemStack.EMPTY : value.stack().copy(); }
    static void set(ItemStack rod,ItemStack bait) { if (!rod.isEmpty() && !bait.isEmpty()) rod.set(TYPE,new Contents(bait.copyWithCount(1))); }
    static int type(ItemStack bait) { return bait.is(SMALL) ? 1 : bait.is(LARGE) ? 2 : 0; }
    private FishingBait() {}
}

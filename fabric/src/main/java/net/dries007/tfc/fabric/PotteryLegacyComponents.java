/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

final class PotteryLegacyComponents
{
    record Alloy(int amount, Map<String, Double> content)
    {
        static final Codec<Alloy> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("amount").forGetter(Alloy::amount),
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).fieldOf("content").forGetter(Alloy::content)).apply(i, Alloy::new));
        static final StreamCodec<RegistryFriendlyByteBuf, Alloy> STREAM = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Alloy::amount,
            ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.DOUBLE), Alloy::content, Alloy::new);
    }
    record Vessel(List<ItemStack> items, Alloy fluid)
    {
        static final Codec<Vessel> CODEC = RecordCodecBuilder.create(i -> i.group(
            ItemStack.OPTIONAL_CODEC.listOf(4, 4).fieldOf("items").forGetter(Vessel::items),
            Alloy.CODEC.fieldOf("fluid").forGetter(Vessel::fluid)).apply(i, Vessel::new));
        static final StreamCodec<RegistryFriendlyByteBuf, Vessel> STREAM = StreamCodec.composite(
            ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list(4)), Vessel::items, Alloy.STREAM, Vessel::fluid, Vessel::new);
        @Override public boolean equals(Object other)
        { return other instanceof Vessel that && ItemStack.listMatches(items, that.items) && fluid.equals(that.fluid); }
        @Override public int hashCode() { return 31 * ItemStack.hashStackList(items) + fluid.hashCode(); }
    }
    record Contents(List<ItemStack> items)
    {
        static final Codec<Contents> CODEC = ItemStack.OPTIONAL_CODEC.listOf().xmap(Contents::new, Contents::items);
        static final StreamCodec<RegistryFriendlyByteBuf, Contents> STREAM = ItemStack.OPTIONAL_STREAM_CODEC
            .apply(ByteBufCodecs.list()).map(Contents::new, Contents::items);
        @Override public boolean equals(Object other) { return other instanceof Contents that && ItemStack.listMatches(items, that.items); }
        @Override public int hashCode() { return ItemStack.hashStackList(items); }
    }
    // Keep the raw upstream payload until every nested stack can be decoded.
    static final DataComponentType<net.minecraft.nbt.CompoundTag> VESSEL = DataComponentType.<net.minecraft.nbt.CompoundTag>builder()
        .persistent(net.minecraft.nbt.CompoundTag.CODEC)
        .networkSynchronized(ByteBufCodecs.fromCodecWithRegistriesTrusted(net.minecraft.nbt.CompoundTag.CODEC)).build();
    static final Codec<net.minecraft.nbt.Tag> RAW_TAG = Codec.PASSTHROUGH.xmap(
        value -> value.convert(net.minecraft.nbt.NbtOps.INSTANCE).getValue(),
        value -> new com.mojang.serialization.Dynamic<>(net.minecraft.nbt.NbtOps.INSTANCE, value));
    static final DataComponentType<net.minecraft.nbt.Tag> CONTENTS = DataComponentType.<net.minecraft.nbt.Tag>builder()
        .persistent(RAW_TAG).networkSynchronized(ByteBufCodecs.fromCodecWithRegistriesTrusted(RAW_TAG)).build();
    static java.util.Optional<Contents> decodeContents(net.minecraft.nbt.Tag tag, net.minecraft.core.HolderGetter.Provider registries)
    { return Contents.CODEC.parse(net.minecraft.resources.RegistryOps.create(net.minecraft.nbt.NbtOps.INSTANCE, registries), tag).result(); }
    static net.minecraft.nbt.Tag encodeContents(List<ItemStack> items, net.minecraft.core.HolderGetter.Provider registries)
    { return Contents.CODEC.encodeStart(net.minecraft.resources.RegistryOps.create(net.minecraft.nbt.NbtOps.INSTANCE, registries), new Contents(items)).getOrThrow(); }
    static void register()
    {
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LFC.id("vessel"), VESSEL);
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LFC.id("contents"), CONTENTS);
    }
}

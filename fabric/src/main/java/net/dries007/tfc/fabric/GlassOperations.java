/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Original TFC glass component: preserves the batch and ordered working steps. */
record GlassOperations(List<Identifier> steps, ItemStack batch)
{
    static final int LIMIT = 24;
    static final GlassOperations EMPTY = new GlassOperations(List.of(), ItemStack.EMPTY);
    static final Codec<GlassOperations> CODEC = RecordCodecBuilder.create(i -> i.group(
        Identifier.CODEC.listOf(0, LIMIT).fieldOf("steps").forGetter(GlassOperations::steps),
        ItemStack.CODEC.optionalFieldOf("stack", ItemStack.EMPTY).forGetter(GlassOperations::batch)
    ).apply(i, GlassOperations::new));
    static final DataComponentType<GlassOperations> TYPE = DataComponentType.<GlassOperations>builder()
        .persistent(CODEC).networkSynchronized(net.minecraft.network.codec.StreamCodec.composite(
            GlassOperation.SAVED_ID_STREAM.apply(ByteBufCodecs.list(LIMIT)), GlassOperations::steps,
            ItemStack.OPTIONAL_STREAM_CODEC, GlassOperations::batch, GlassOperations::new)).build();

    static void register() { Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LFC.id("glass"), TYPE); }
    GlassOperations append(Identifier op)
    {
        if (batch.isEmpty() || steps.size() >= LIMIT || GlassOperation.byId(op) == null) return this;
        final List<Identifier> copy = new ArrayList<>(steps);
        copy.add(op);
        return new GlassOperations(List.copyOf(copy), batch.copy());
    }
    @Override public boolean equals(Object other)
    {
        return other instanceof GlassOperations value && steps.equals(value.steps) && ItemStack.matches(batch, value.batch);
    }
    @Override public int hashCode() { return Objects.hash(steps, ItemStack.hashItemAndComponents(batch)); }
}

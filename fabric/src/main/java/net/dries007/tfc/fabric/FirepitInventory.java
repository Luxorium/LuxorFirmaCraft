/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

final class FirepitInventory
{
    private static final String UNRESOLVED = "unresolved_inventory";

    static List<CompoundTag> load(ValueInput input, NonNullList<ItemStack> slots)
    {
        final List<CompoundTag> entries = new ArrayList<>();
        input.read("Items", CompoundTag.CODEC.listOf()).ifPresent(entries::addAll);
        input.read("inventory", CompoundTag.CODEC).ifPresent(old -> {
            entries.addAll(old.getListOrEmpty("Items").compoundStream().toList());
            entries.addAll(old.getCompoundOrEmpty("inventory").getListOrEmpty("Items").compoundStream().toList());
        });
        input.read(UNRESOLVED, CompoundTag.CODEC.listOf()).ifPresent(entries::addAll);
        final var ops = input.lookup().createSerializationContext(NbtOps.INSTANCE);
        final List<CompoundTag> unresolved = new ArrayList<>();
        for (CompoundTag raw : entries)
        {
            final var decoded = ItemStackWithSlot.CODEC.parse(ops, raw).result();
            if (decoded.isPresent() && decoded.get().isValidInContainer(slots.size()) && slots.get(decoded.get().slot()).isEmpty())
                slots.set(decoded.get().slot(), decoded.get().stack());
            else unresolved.add(raw.copy());
        }
        return unresolved;
    }

    static void save(ValueOutput output, List<CompoundTag> unresolved)
    {
        if (!unresolved.isEmpty()) output.store(UNRESOLVED, CompoundTag.CODEC.listOf(), unresolved);
    }

    static CompoundTag salvage(List<CompoundTag> unresolved)
    {
        final ListTag entries = new ListTag();
        for (CompoundTag raw : unresolved) entries.add(raw.copy());
        final CompoundTag data = new CompoundTag();
        data.put(UNRESOLVED, entries);
        return data;
    }

    static boolean reserved(List<CompoundTag> unresolved, int slot)
    {
        return unresolved.stream().anyMatch(tag -> tag.getIntOr("Slot", -1) == slot);
    }
}

/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;

final class PotterySavedInventory
{
    /** Returns the untouched inventory when any entry cannot be read. */
    static CompoundTag load(ValueInput input, String name, NonNullList<ItemStack> slots)
    {
        slots.clear();
        final ValueInput contents = input.child(name).orElse(input);
        final var raw = contents.read("Items", PotteryLegacyComponents.RAW_TAG);
        // A partially decoded list loses the unrecognized entries. Keep the full raw
        // inventory until the registry can decode every stack.
        final var decoded = raw.flatMap(tag -> ItemStackWithSlot.CODEC.listOf()
            .parse(contents.lookup().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), tag).result());
        if (raw.isPresent() && (decoded.isEmpty() || (decoded.get().stream().anyMatch(entry -> !entry.isValidInContainer(slots.size()))
                || decoded.get().stream().map(ItemStackWithSlot::slot).distinct().count() != decoded.get().size())))
        {
            CompoundTag unresolved = input.read(name, CompoundTag.CODEC).orElseGet(CompoundTag::new);
            unresolved.put("Items", raw.get().copy());
            return unresolved;
        }
        if (decoded.isPresent()) for (var entry : decoded.get()) slots.set(entry.slot(), entry.stack());
        return null;
    }
}

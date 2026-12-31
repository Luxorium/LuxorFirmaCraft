/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import com.mojang.datafixers.DSL;
import com.mojang.datafixers.DataFixer;
import com.mojang.serialization.Dynamic;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.fixes.References;

/** Vanilla does not traverse the contents of block entities whose IDs are outside its schema. */
public record LegacyBlockEntities(DataFixer fixer, int from, int to)
{
    public static void upgrade(CompoundTag chunk, DataFixer fixer, int from, int to)
    {
        if (!(chunk.get("block_entities") instanceof ListTag entities) || entities.isEmpty()) return;
        final LegacyBlockEntities context = new LegacyBlockEntities(fixer, from, to);
        for (Tag entry : entities)
        {
            if (!(entry instanceof CompoundTag entity)) continue;
            final String id = entity.getStringOr("id", "");
            if (!id.startsWith("tfc:")) continue;
            if (id.equals("tfc:sign") || id.equals("tfc:hanging_sign"))
            {
                context.sign(entity.get("front_text"));
                context.sign(entity.get("back_text"));
            }
            if (entity.get("CustomName") instanceof StringTag name)
                entity.put("CustomName", context.fix(References.TEXT_COMPONENT, name));
            context.inventory(entity);
        }
    }

    private void sign(Tag value)
    {
        if (value instanceof CompoundTag face)
        {
            messages(face.get("messages"));
            messages(face.get("filtered_messages"));
        }
    }

    private void messages(Tag value)
    {
        if (!(value instanceof ListTag lines)) return;
        for (int i = 0; i < lines.size(); i++)
            if (lines.get(i) instanceof StringTag line)
                lines.set(i, fix(References.TEXT_COMPONENT, line));
    }

    private void inventory(CompoundTag parent)
    {
        // Stay within the inventory schema. Arbitrary plugin data must be preserved verbatim.
        items(parent.get("Items"));
        items(parent.get("items"));
        items(parent.get("excess"));
        if (parent.get("inventory") instanceof CompoundTag inner) inventory(inner);
    }

    private void items(Tag value)
    {
        if (!(value instanceof ListTag stacks)) return;
        for (int i = 0; i < stacks.size(); i++)
        {
            if (!(stacks.get(i) instanceof CompoundTag stack) || !stack.contains("id")) continue;
            if (!(stack.get("components") instanceof CompoundTag components)) continue;
            if (components.get("tfc:vessel") instanceof CompoundTag vessel) items(vessel.get("items"));
            if (!components.keySet().stream().anyMatch(key -> key.startsWith("minecraft:"))) continue;
            if (fix(References.ITEM_STACK, stack) instanceof CompoundTag fixed && fixed.contains("id"))
            {
                if (stack.get("Slot") instanceof Tag slot) fixed.put("Slot", slot);
                stacks.set(i, fixed);
            }
        }
    }

    private Tag fix(DSL.TypeReference type, Tag value)
    {
        return fixer.update(type, new Dynamic<>(NbtOps.INSTANCE, value), from, to).getValue();
    }
}

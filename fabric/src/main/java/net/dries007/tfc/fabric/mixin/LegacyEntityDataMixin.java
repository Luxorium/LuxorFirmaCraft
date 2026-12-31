/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import net.dries007.tfc.fabric.TFCChunkGenerator;

@Mixin(EntityStorage.class)
abstract class LegacyEntityDataMixin
{
    @Shadow @Final private ServerLevel level;

    @WrapOperation(method = "lambda$loadEntities$0", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/chunk/storage/SimpleRegionStorage;upgradeChunkTag(Lnet/minecraft/nbt/CompoundTag;I)Lnet/minecraft/nbt/CompoundTag;"))
    private CompoundTag tfc$upgradeChunk(SimpleRegionStorage storage, CompoundTag input, int fallback, Operation<CompoundTag> upgrade)
    {
        if (input.getIntOr("DataVersion", fallback) != 3955 || !(level.getChunkSource().getGenerator() instanceof TFCChunkGenerator))
            return upgrade.call(storage, input, fallback);

        // An unknown TFC entity can prevent vanilla's equipment fix from running on the entire list.
        // Send vanilla entities through the original fixer together, then restore the original order.
        final ListTag entities = input.getListOrEmpty("Entities");
        final ListTag vanilla = new ListTag();
        boolean tfc = false;
        for (var tag : entities)
        {
            if (!(tag instanceof CompoundTag entity)) continue;
            final String id = entity.getStringOr("id", "");
            if (id.startsWith("minecraft:")) vanilla.add(entity);
            else if (id.startsWith("tfc:")) tfc = true;
        }
        if (!tfc) return upgrade.call(storage, input, fallback);

        if (vanilla.isEmpty())
        {
            final CompoundTag result = upgrade.call(storage, input, fallback);
            tfc$upgradeEntities(result.getListOrEmpty("Entities"));
            return result;
        }
        final CompoundTag base = input.copy();
        base.put("Entities", vanilla.copy());
        final CompoundTag fixed = upgrade.call(storage, base, fallback);
        final ListTag upgraded = fixed.getListOrEmpty("Entities");
        if (upgraded.size() != vanilla.size()) throw new IllegalStateException("Unexpected entity count after TFC data conversion");
        final ListTag merged = new ListTag();
        int index = 0;
        for (var tag : entities)
        {
            if (tag instanceof CompoundTag entity && entity.getStringOr("id", "").startsWith("minecraft:"))
            {
                final CompoundTag current = upgraded.getCompoundOrEmpty(index++);
                if (!java.util.Objects.equals(entity.get("UUID"), current.get("UUID")))
                    throw new IllegalStateException("Unexpected entity order after TFC data conversion");
                merged.add(current);
            }
            else merged.add(tag.copy());
        }
        tfc$upgradeEntities(merged);
        fixed.put("Entities", merged);
        return fixed;
    }

    // Modded entities still need the attribute IDs introduced after 1.21.1.
    @Unique
    private static void tfc$upgradeEntities(ListTag entities)
    {
        for (var tag : entities)
        {
            if (!(tag instanceof CompoundTag entity)) continue;
            if (entity.get("Passengers") instanceof ListTag passengers) tfc$upgradeEntities(passengers);
            if (!(entity.get("attributes") instanceof ListTag attributes)) continue;
            for (var entry : attributes)
            {
                if (!(entry instanceof CompoundTag attribute)) continue;
                final String id = attribute.getStringOr("id", "");
                if (!id.startsWith("minecraft:generic.") && !id.startsWith("minecraft:zombie.") &&
                    !id.startsWith("minecraft:horse.") && !id.startsWith("minecraft:player.")) continue;
                final Identifier current = Identifier.tryParse("minecraft:" + id.substring(id.indexOf('.') + 1));
                if (current != null && BuiltInRegistries.ATTRIBUTE.containsKey(current))
                    attribute.putString("id", current.toString());
            }
        }
    }
}

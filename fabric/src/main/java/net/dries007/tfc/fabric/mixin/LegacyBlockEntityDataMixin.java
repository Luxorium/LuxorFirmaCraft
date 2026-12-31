/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.DataFixer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.dries007.tfc.fabric.LegacyBlockEntities;

@Mixin(SimpleRegionStorage.class)
abstract class LegacyBlockEntityDataMixin
{
    // Read the actual source and destination versions. Running this on a modern chunk would
    // interpret literal player-entered JSON as a component for a second time.
    @WrapOperation(method = "upgradeChunkTag(Lnet/minecraft/nbt/CompoundTag;ILnet/minecraft/nbt/CompoundTag;I)Lnet/minecraft/nbt/CompoundTag;",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/util/datafix/DataFixTypes;update(Lcom/mojang/datafixers/DataFixer;Lnet/minecraft/nbt/CompoundTag;II)Lnet/minecraft/nbt/CompoundTag;"))
    private CompoundTag tfc$fixBlockEntityFields(DataFixTypes type, DataFixer fixer, CompoundTag source, int from, int to, Operation<CompoundTag> update)
    {
        final CompoundTag result = update.call(type, fixer, source, from, to);
        if (type == DataFixTypes.CHUNK && from == 3955 && to > from)
            LegacyBlockEntities.upgrade(result, fixer, from, to);
        return result;
    }
}

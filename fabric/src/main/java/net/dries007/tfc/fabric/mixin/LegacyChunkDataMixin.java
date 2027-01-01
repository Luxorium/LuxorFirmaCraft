/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric.mixin;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.dries007.tfc.fabric.AlphaBlockStates;
import net.dries007.tfc.fabric.LegacyChunkData;

@Mixin(SerializableChunkData.class)
abstract class LegacyChunkDataMixin implements LegacyChunkData.ImportMarker
{
    @Unique private boolean tfc$legacyImported;

    @Inject(method = "parse", at = @At("HEAD"))
    private static void tfc$importLegacyAttachment(LevelHeightAccessor height, PalettedContainerFactory containers, CompoundTag root,
        CallbackInfoReturnable<SerializableChunkData> cir)
    {
        AlphaBlockStates.upgrade(root);
        LegacyChunkData.importInto(root);
    }

    @Inject(method = "write", at = @At("RETURN"))
    private void tfc$markBlockStates(CallbackInfoReturnable<CompoundTag> cir)
    {
        AlphaBlockStates.mark(cir.getReturnValue());
    }

    @Inject(method = "parse", at = @At("RETURN"))
    private static void tfc$markImportedData(LevelHeightAccessor height, PalettedContainerFactory containers, CompoundTag root,
        CallbackInfoReturnable<SerializableChunkData> cir)
    {
        final SerializableChunkData data = cir.getReturnValue();
        if (data != null && root.getCompound("neoforge:attachments").flatMap(tag -> tag.getCompound("tfc:chunk_data")).isPresent())
            ((LegacyChunkData.ImportMarker) (Object) data).tfc$markLegacyChunkImport();
    }

    @Override
    public void tfc$markLegacyChunkImport()
    {
        tfc$legacyImported = true;
    }

    @Inject(method = "read", at = @At("RETURN"))
    private void tfc$markImportedChunkUnsaved(ServerLevel level, PoiManager poi, RegionStorageInfo storage, ChunkPos pos,
        CallbackInfoReturnable<ProtoChunk> cir)
    {
        final ProtoChunk chunk = cir.getReturnValue();
        if (tfc$legacyImported && chunk != null) chunk.markUnsaved();
    }
}

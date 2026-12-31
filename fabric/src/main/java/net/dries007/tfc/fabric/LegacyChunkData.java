/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.chunk.ChunkAccess;

public final class LegacyChunkData
{
    private static final String NEOFORGE_ATTACHMENTS = "neoforge:attachments";
    private static final String LEGACY_KEY = "tfc:chunk_data";
    private static final String FABRIC_ATTACHMENTS = "fabric:attachments";
    private static final String FABRIC_KEY = "tfc:legacy_chunk_data";
    private static final class Attachments
    {
        private static final AttachmentType<CompoundTag> DATA = AttachmentRegistry.createPersistent(LFC.id("legacy_chunk_data"), CompoundTag.CODEC);
    }

    public static void register()
    {
        Attachments.DATA.identifier();
    }

    /** Returns a copy of the original NeoForge chunk data, if present. */
    public static Optional<CompoundTag> get(ChunkAccess chunk)
    {
        return Optional.ofNullable(chunk.getAttached(Attachments.DATA)).map(CompoundTag::copy);
    }

    /** Adds the old value to the temporary NBT being parsed by Fabric's attachment loader. */
    public static boolean importInto(CompoundTag root)
    {
        final Tag rawAttachments = root.get(NEOFORGE_ATTACHMENTS);
        if (rawAttachments == null) return false;
        if (!(rawAttachments instanceof CompoundTag oldAttachments))
            throw new IllegalStateException("Invalid NeoForge chunk attachments");
        final Tag rawLegacy = oldAttachments.get(LEGACY_KEY);
        if (rawLegacy == null) return false;
        if (!(rawLegacy instanceof CompoundTag legacy))
            throw new IllegalStateException("Invalid TFC chunk data attachment");

        final Tag rawFabric = root.get(FABRIC_ATTACHMENTS);
        if (rawFabric != null && !(rawFabric instanceof CompoundTag))
            throw new IllegalStateException("Invalid Fabric chunk attachments");
        final CompoundTag fabric = rawFabric == null ? new CompoundTag() : (CompoundTag) rawFabric;
        final Tag existing = fabric.get(FABRIC_KEY);
        if (existing != null && !existing.equals(legacy))
            throw new IllegalStateException("Conflicting legacy TFC chunk data attachments");
        if (existing == null)
        {
            fabric.put(FABRIC_KEY, legacy.copy());
            if (rawFabric == null) root.put(FABRIC_ATTACHMENTS, fabric);
        }
        return true;
    }

    public interface ImportMarker
    {
        void tfc$markLegacyChunkImport();
    }

    private LegacyChunkData() {}
}

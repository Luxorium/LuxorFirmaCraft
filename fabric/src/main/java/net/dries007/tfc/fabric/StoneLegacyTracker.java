/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;

/** Reads, but never consumes or modifies, the original NeoForge world attachment. */
final class StoneLegacyTracker
{
    record Landslide(BlockPos pos, int ticks) {}
    record Data(List<StoneCollapseData.Collapse> collapses, List<Landslide> landslides, Set<BlockPos> isolated) {}
    private StoneLegacyTracker() {}

    static Optional<Data> read(ServerLevel level)
    {
        Path root=level.getServer().getWorldPath(LevelResource.ROOT);
        Path dimension=DimensionType.getStorageFolder(level.dimension(),root);
        List<Path> candidates=new ArrayList<>(List.of(dimension.resolve("data/neoforge_data_attachments.dat"),
            dimension.resolve("data/minecraft/neoforge_data_attachments.dat")));
        if(level.dimension()==Level.OVERWORLD)
        {
            candidates.add(root.resolve("dimensions/minecraft/overworld/data/neoforge_data_attachments.dat"));
            candidates.add(root.resolve("dimensions/minecraft/overworld/data/minecraft/neoforge_data_attachments.dat"));
        }
        for(Path file:candidates)
        {
            if(Files.notExists(file,LinkOption.NOFOLLOW_LINKS)) continue;
            try
            {
                if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS) || !file.toRealPath().startsWith(root.toRealPath()))
                    throw new IOException("Invalid attachment path");
                CompoundTag rootTag=NbtIo.readCompressed(file,NbtAccounter.create(16 << 20));
                if(rootTag.getIntOr("DataVersion",-1)!=3955) continue;
                Optional<CompoundTag> tracker=rootTag.getCompoundOrEmpty("data").getCompound("tfc:world");
                if(tracker.isPresent()) return Optional.of(parse(tracker.get()));
            }
            catch(IOException | RuntimeException e) { throw new IllegalStateException("Cannot import legacy stone tracker from "+file,e); }
        }
        return Optional.empty();
    }

    static Data parse(CompoundTag tag)
    {
        List<StoneCollapseData.Collapse> collapses=new ArrayList<>();
        var collapseList=tag.getList("collapsesInProgress").orElseThrow();
        for(int i=0;i<collapseList.size();i++)
        {
            CompoundTag entry=collapseList.getCompound(i).orElseThrow();
            BlockPos center=BlockPos.of(entry.getLong("centerPos").orElseThrow());
            double radius=entry.getDouble("radiusSquared").orElseThrow();
            if(!Double.isFinite(radius) || radius<0) throw new IllegalArgumentException("Invalid collapse radius");
            Set<BlockPos> next=new HashSet<>();
            for(long packed:entry.getLongArray("nextPositions").orElseThrow()) next.add(BlockPos.of(packed));
            if(!next.isEmpty()) collapses.add(new StoneCollapseData.Collapse(center,Set.copyOf(next),radius));
        }
        List<Landslide> landslides=new ArrayList<>();
        var list=tag.getList("landslideTicks").orElseThrow();
        for(int i=0;i<list.size();i++)
        {
            CompoundTag entry=list.getCompound(i).orElseThrow();
            landslides.add(new Landslide(BlockPos.of(entry.getLong("pos").orElseThrow()),Math.max(1,entry.getInt("ticks").orElseThrow())));
        }
        Set<BlockPos> isolated=new HashSet<>();
        for(long packed:tag.getLongArray("isolatedPositions").orElseThrow()) isolated.add(BlockPos.of(packed));
        return new Data(List.copyOf(collapses),List.copyOf(landslides),Set.copyOf(isolated));
    }
}

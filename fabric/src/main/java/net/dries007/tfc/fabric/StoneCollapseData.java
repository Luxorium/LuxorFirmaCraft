/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

final class StoneCollapseData extends SavedData
{
    record Collapse(BlockPos center, Set<BlockPos> next, double radiusSquared)
    {
        static final Codec<Collapse> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.fieldOf("center").forGetter(Collapse::center),
            BlockPos.CODEC.listOf().xmap(Set::copyOf, List::copyOf).fieldOf("next").forGetter(Collapse::next),
            Codec.doubleRange(0, Double.MAX_VALUE).fieldOf("radius_squared").forGetter(Collapse::radiusSquared)
        ).apply(i, Collapse::new));
    }

    private static final Codec<StoneCollapseData> CODEC = RecordCodecBuilder.create(i -> i.group(
        Collapse.CODEC.listOf().optionalFieldOf("collapses", List.of()).forGetter(data -> data.collapses),
        Codec.BOOL.optionalFieldOf("legacy_imported", false).forGetter(data -> data.legacyImported)
    ).apply(i, StoneCollapseData::new));
    private static final SavedDataType<StoneCollapseData> TYPE = new SavedDataType<>(
        LFC.id("stone_collapses"), StoneCollapseData::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final List<Collapse> collapses;
    private boolean legacyImported;

    private StoneCollapseData()
    {
        collapses = new ArrayList<>();
    }

    private StoneCollapseData(List<Collapse> collapses, boolean legacyImported)
    {
        this.collapses = new ArrayList<>(collapses);
        this.legacyImported = legacyImported;
    }

    static StoneCollapseData get(ServerLevel level)
    {
        StoneCollapseData data=level.getDataStorage().computeIfAbsent(TYPE);
        if (!data.legacyImported)
        {
            StoneLegacyTracker.read(level).ifPresent(old -> data.collapses.addAll(old.collapses()));
            data.legacyImported=true;
            data.setDirty();
        }
        return data;
    }

    List<Collapse> collapses()
    {
        return collapses;
    }

    void add(Collapse collapse)
    {
        collapses.add(collapse);
        setDirty();
    }

    void replace(List<Collapse> updated)
    {
        collapses.clear();
        collapses.addAll(updated);
        setDirty();
    }
}

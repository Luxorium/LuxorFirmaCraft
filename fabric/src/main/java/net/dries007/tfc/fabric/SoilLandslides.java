/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

public final class SoilLandslides
{
    private static final TagKey<Block> BREAKS_WHEN_ISOLATED = TagKey.create(Registries.BLOCK, LFC.id("breaks_when_isolated"));
    private static final TagKey<Block> CAN_LANDSLIDE = TagKey.create(Registries.BLOCK, LFC.id("can_landslide"));

    static void register()
    {
        ServerTickEvents.END_LEVEL_TICK.register(SoilLandslides::tick);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            if (success) for (ServerLevel level : server.getAllLevels()) Data.get(level).clearCache();
        });
    }

    public static void changed(ServerLevel level, BlockPos pos)
    {
        if (!level.isLoaded(pos)) return;
        final Data data = Data.get(level);
        schedule(level, pos, data);
        for (Direction direction : Direction.values()) schedule(level, pos.relative(direction), data);
    }

    public static boolean replacesVanillaFall(ServerLevel level, BlockPos pos, BlockState state)
    {
        if (StoneRecipe.find(level, StoneRecipe.Kind.LANDSLIDE, state, null) == null) return false;
        // Also covers vanilla ticks that were already queued when a world or its recipes loaded.
        defer(level, pos);
        return true;
    }

    /** Retain an overdue direct landslide check until neighboring chunks load. */
    static void defer(ServerLevel level,BlockPos pos)
    {
        if (!level.isInsideBuildHeight(pos) || !level.isLoaded(pos)) return;
        Data data=Data.get(level);
        if(data.canSlide(level,level.getBlockState(pos)) && data.pending.putIfAbsent(pos.immutable(),level.getGameTime()+2)==null) data.setDirty();
    }

    private static void schedule(ServerLevel level, BlockPos pos, Data data)
    {
        if (!level.isInsideBuildHeight(pos) || !level.isLoaded(pos)) return;
        final BlockState state = level.getBlockState(pos);
        if (state.is(BREAKS_WHEN_ISOLATED) && data.isolated.add(pos.immutable())) data.setDirty();
        // StoneSlide blocks already use persistent vanilla scheduled ticks.
        if (state.isAir() || state.getBlock() instanceof StoneSlide || !data.canSlide(level, state)) return;
        if (data.pending.putIfAbsent(pos.immutable(), level.getGameTime() + 2) == null) data.setDirty();
    }

    private static void tick(ServerLevel level)
    {
        final Data data = Data.get(level);
        processIsolated(level,data);
        if (data.pending.isEmpty()) return;
        final List<BlockPos> ready = new ArrayList<>();
        final var iterator = data.pending.entrySet().iterator();
        while (iterator.hasNext())
        {
            final var entry = iterator.next();
            final BlockPos pos = entry.getKey();
            if (!level.isInsideBuildHeight(pos))
            {
                iterator.remove();
                data.setDirty();
            }
            else if (entry.getValue() <= level.getGameTime() && level.isLoaded(pos) && StonePhysics.isAreaLoaded(level,pos))
            {
                iterator.remove();
                ready.add(pos);
                data.setDirty();
            }
        }
        for (BlockPos pos : ready)
        {
            final BlockState state = level.getBlockState(pos);
            // Migrated NeoForge queues may contain StoneSlide blocks even though
            // newly scheduled ones use vanilla block ticks.
            if (state.getBlock() instanceof StoneSlide || data.canSlide(level, state))
                StoneSlide.trySlide(level, pos, state, level.getRandom());
        }
    }

    private static void processIsolated(ServerLevel level, Data data)
    {
        if(data.isolated.isEmpty()) return;
        List<BlockPos> ready=new ArrayList<>();
        var iterator=data.isolated.iterator();
        while(iterator.hasNext())
        {
            BlockPos pos=iterator.next();
            if(!level.isInsideBuildHeight(pos)) { iterator.remove(); data.setDirty(); continue; }
            if(!level.isLoaded(pos)) continue;
            boolean loaded=true;
            for(Direction side:Direction.values()) if(level.isInsideBuildHeight(pos.relative(side)) && !level.isLoaded(pos.relative(side))) { loaded=false; break; }
            if(!loaded) continue;
            iterator.remove(); data.setDirty(); ready.add(pos);
        }
        for(BlockPos pos:ready)
        {
            BlockState state=level.getBlockState(pos);
            if(!state.is(BREAKS_WHEN_ISOLATED)) continue;
            boolean isolated=true;
            for(Direction side:Direction.values())
            {
                BlockPos neighbor=pos.relative(side);
                if(!level.getBlockState(neighbor).getCollisionShape(level,neighbor).isEmpty()) { isolated=false; break; }
            }
            if(!isolated) continue;
            if(state.getBlock() instanceof StoneRaw)
            {
                if(level.removeBlock(pos,false)) Block.popResource(level,pos,new ItemStack(state.getBlock()));
            }
            else level.destroyBlock(pos,true);
        }
    }

    private static final class Data extends SavedData
    {
        private record Entry(BlockPos pos, long due)
        {
            static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Entry::pos),
                Codec.LONG.fieldOf("due").forGetter(Entry::due)
            ).apply(i, Entry::new));
        }
        private static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
            Entry.CODEC.listOf().optionalFieldOf("pending", List.of()).forGetter(Data::entries),
            BlockPos.CODEC.listOf().optionalFieldOf("isolated", List.of()).forGetter(data -> List.copyOf(data.isolated)),
            Codec.BOOL.optionalFieldOf("legacy_imported", false).forGetter(data -> data.legacyImported)
        ).apply(i, Data::new));
        private static final SavedDataType<Data> TYPE = new SavedDataType<>(LFC.id("soil_landslides"), Data::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
        private final Map<BlockPos, Long> pending = new HashMap<>();
        private final Set<BlockPos> isolated = new HashSet<>();
        private boolean legacyImported;
        private final Map<Block, Boolean> cache = new IdentityHashMap<>();
        private RecipeManager recipes;

        private Data() {}
        private Data(List<Entry> entries, List<BlockPos> isolated, boolean legacyImported)
        {
            entries.forEach(e -> pending.merge(e.pos(), e.due(), Math::min));
            this.isolated.addAll(isolated);
            this.legacyImported=legacyImported;
        }
        private List<Entry> entries() { return pending.entrySet().stream().map(e -> new Entry(e.getKey(), e.getValue())).toList(); }
        static Data get(ServerLevel level)
        {
            Data data=level.getDataStorage().computeIfAbsent(TYPE);
            if(!data.legacyImported)
            {
                StoneLegacyTracker.read(level).ifPresent(old -> {
                    for(var entry:old.landslides()) data.pending.merge(entry.pos(),level.getGameTime()+entry.ticks(),Math::min);
                    data.isolated.addAll(old.isolated());
                });
                data.legacyImported=true;
                data.setDirty();
            }
            return data;
        }
        void clearCache() { cache.clear(); recipes = null; }
        boolean canSlide(ServerLevel level, BlockState state)
        {
            final RecipeManager current = level.getServer().getRecipeManager();
            if (recipes != current) { recipes = current; cache.clear(); }
            return cache.computeIfAbsent(state.getBlock(), block -> state.is(CAN_LANDSLIDE)
                || StoneRecipe.find(level, StoneRecipe.Kind.LANDSLIDE, state, null) != null);
        }
    }
}

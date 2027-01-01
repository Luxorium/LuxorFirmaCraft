/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.IdentityHashMap;
import java.util.Map;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.dries007.tfc.fabric.world.TFCAquifer;

/** Source TFC's per-column landslide stabilization and exposed rock hardening. */
public final class Erosion implements Feature
{
    private static final Erosion INSTANCE = new Erosion();
    private static final MapCodec<Erosion> CODEC = MapCodec.unit(INSTANCE);
    private static final TagKey<Block> CAN_LANDSLIDE = TagKey.create(Registries.BLOCK, LFC.id("can_landslide"));
    private static final class Salinity
    {
        private static final AttachmentType<boolean[]> DATA = AttachmentRegistry.create(LFC.id("erosion_salinity"));
    }
    public static void register()
    {
        Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("erosion_pass"), CODEC);
        Salinity.DATA.identifier();
    }
    static void rememberSalinity(ChunkAccess incoming, boolean[] salinity)
    {
        final ChunkAccess chunk = incoming instanceof ImposterProtoChunk impostor ? impostor.getWrapped() : incoming;
        chunk.setAttached(Salinity.DATA, salinity.clone());
    }
    static boolean erode(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) { return INSTANCE.place(level, generator, random, origin); }
    @Override public MapCodec<Erosion> codec() { return CODEC; }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin)
    {
        if (!(generator instanceof TFCChunkGenerator tfc)) return false;
        final ChunkAccess chunk = level.getChunk(origin);
        final ChunkPos cp = chunk.getPos();
        final int x0 = cp.getMinBlockX(), z0 = cp.getMinBlockZ(), minY = generator.getMinY();
        final GeologyRegion region = tfc.region(level.getSeed());
        final TFCAquifer aquifer = tfc.erosionAquifer(level, chunk);
        final ChunkAccess actual = chunk instanceof ImposterProtoChunk impostor ? impostor.getWrapped() : chunk;
        final boolean[] salinity = actual.removeAttached(Salinity.DATA);
        final Map<BlockState, Boolean> slides = new IdentityHashMap<>();
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++)
        {
            final int x = x0 + dx, z = z0 + dz;
            final int baseHeight = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            final int surface = GeneratedChunkData.surfaceHeight(chunk, x, z).orElse(baseHeight);
            final GeologyLayers.Rock[] rocks = region.layers.column(region, x, z, surface, minY, Math.max(minY, baseHeight));
            boolean prevCanSlide = false;
            int lastSafeY = baseHeight;
            Block prevHardened = null;
            cursor.set(x, baseHeight, z);
            for (int y = baseHeight; y >= minY; y--)
            {
                cursor.setY(y);
                final BlockState state = chunk.getBlockState(cursor);
                final boolean canSlide = !state.isAir() && slides.computeIfAbsent(state,
                    s -> s.is(CAN_LANDSLIDE) || StoneRecipe.find(level.getLevel(), StoneRecipe.Kind.LANDSLIDE, s, null) != null);
                final boolean fragile = state.isAir() || !state.isFaceSturdy(level, cursor, Direction.UP);
                if (prevCanSlide)
                {
                    if (!canSlide)
                    {
                        if (fragile)
                        {
                            if (lastSafeY > y + 2)
                            {
                                cursor.setY(y + 1);
                                set(level, chunk, cursor, rocks[y + 1 - minY].hardened());
                            }
                            else
                            {
                                cursor.setY(y + 2);
                                final boolean aboveAir = chunk.getBlockState(cursor).isAir();
                                cursor.setY(y + 1);
                                final BlockState fluid = aquifer == null ? null : aquifer.sampleState(x, y + 1, z, -1, salinity != null ? salinity[dx + 16 * dz] : tfc.erosionSalty(level, x, z));
                                set(level, chunk, cursor, aboveAir && fluid != null ? fluid : rocks[y + 1 - minY].hardened());
                            }
                        }
                        prevCanSlide = false;
                        lastSafeY = y;
                    }
                }
                else if (!canSlide) lastSafeY = y;
                else prevCanSlide = true;

                if (fragile)
                {
                    if (prevHardened != null)
                    {
                        cursor.setY(y + 1);
                        set(level, chunk, cursor, prevHardened.defaultBlockState());
                    }
                    prevHardened = null;
                }
                else
                {
                    final BlockState target = region.layers.hardened(state.getBlock());
                    prevHardened = target != null ? target.getBlock() : null;
                }
            }
        }
        return true;
    }

    private static void set(WorldGenLevel level, ChunkAccess chunk, BlockPos pos, BlockState state)
    {
        final BlockState previous = chunk.setBlockState(pos, state, 0);
        if (previous != null && previous.hasBlockEntity()) chunk.removeBlockEntity(pos);
        final BlockPos post = state.getPostProcessPos(level, pos);
        if (post != null) chunk.markPosForPostProcessing(post);
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.HashMap;
import java.util.Map;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Cave decoration in the original placed-feature order and random stream. */
record CaveFeatures(String group) implements Feature
{
    private static final MapCodec<CaveFeatures> CODEC = Codec.STRING.fieldOf("group").xmap(CaveFeatures::new, CaveFeatures::group);
    private static JsonObject data;

    static void register()
    {
        data = Geology.template("cave_features");
        LFC.block("icicle", Icicle::new);
        Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("cave_decoration"), CODEC);
    }
    @Override public MapCodec<CaveFeatures> codec() { return CODEC; }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin)
    {
        if (!(generator instanceof TFCChunkGenerator)) return false;
        final JsonObject spec = data.getAsJsonObject(group);
        if (spec == null) return false;
        if (spec.has("climate"))
        {
            final boolean fuzzy = spec.getAsJsonObject("climate").has("fuzzy") && spec.getAsJsonObject("climate").get("fuzzy").getAsBoolean();
            if (!new Vegetation.Site(level, origin, generator.getSeaLevel()).at(origin).allows(Vegetation.climate(spec), fuzzy, random)) return false;
        }
        if (group.equals("cave_spike") || group.equals("large_cave_spike") || group.equals("cave_column"))
            return masked(level, origin, random);
        return thin(level, origin, random, spec.getAsJsonObject("config"));
    }

    private boolean masked(WorldGenLevel level, BlockPos origin, RandomSource random)
    {
        final ChunkAccess chunk = level.getChunk(origin);
        final CaveMask.Snapshot mask = CaveMask.get(chunk);
        final int minY = mask.minY() + (group.equals("cave_spike") ? 0 : 25);
        final int chance = group.equals("cave_spike") ? 5 : group.equals("large_cave_spike") ? 167 : 667;
        final int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        final GeologyRegion region = Geology.region(level);
        final Map<GeologyLayers.Rock, BlockState> spikes = new HashMap<>();
        for (int bit = mask.bits().nextSetBit(0); bit >= 0; bit = mask.bits().nextSetBit(bit + 1))
        {
            final int y = mask.minY() + (bit >> 8);
            if (y < minY || random.nextFloat() >= 1f / chance) continue;
            final BlockPos pos = new BlockPos(x0 + (bit & 15), y, z0 + ((bit >> 4) & 15));
            if (group.equals("cave_column")) column(level, pos, random, region);
            else spike(level, pos, random, region, spikes, group.equals("large_cave_spike"));
        }
        return true;
    }

    private static void spike(WorldGenLevel level, BlockPos pos, RandomSource random, GeologyRegion region,
                              Map<GeologyLayers.Rock, BlockState> spikes, boolean large)
    {
        Direction direction = random.nextBoolean() ? Direction.UP : Direction.DOWN;
        GeologyLayers.Rock rock = wallRock(level, pos.relative(direction.getOpposite()), region);
        if (rock == null)
        {
            direction = direction.getOpposite();
            rock = wallRock(level, pos.relative(direction.getOpposite()), region);
        }
        if (rock == null) return;
        BlockState state = spikes.get(rock);
        if (!spikes.containsKey(rock)) { state = spikeState(rock, region); spikes.put(rock, state); }
        if (state == null || !state.hasProperty(StoneSpike.PART) || !state.hasProperty(StoneFluidBlock.FLUID)) return;
        if (large) large(level, pos, state, rock.hardened(), direction, random);
        else small(level, pos, state, rock.hardened(), direction, random.nextFloat());
    }

    private static GeologyLayers.Rock wallRock(WorldGenLevel level, BlockPos pos, GeologyRegion region)
    {
        final BlockState state = level.getBlockState(pos);
        final GeologyLayers.Rock rock = region.layers.rock(state.getBlock());
        return rock != null && (state.is(rock.raw().getBlock()) || state.is(rock.hardened().getBlock())) ? rock : null;
    }

    private static BlockState spikeState(GeologyLayers.Rock rock, GeologyRegion region)
    {
        final Identifier id;
        if (region.settings != null)
        {
            final var holder = region.settings.rockLayerSettings().rocks().get(rock.id());
            id = holder == null ? null : holder.value().spike().orElse(null);
        }
        else
        {
            final JsonObject spec = Geology.template("rock_settings/" + rock.id());
            id = spec.has("spike") ? Identifier.parse(spec.get("spike").getAsString()) : null;
        }
        return id == null ? null : BuiltInRegistries.BLOCK.getOptional(id).map(Block::defaultBlockState).orElse(null);
    }

    private static void small(WorldGenLevel level, BlockPos pos, BlockState spike, BlockState hardened, Direction direction, float size)
    {
        final BlockPos wall = pos.relative(direction.getOpposite());
        if (level.getBlockState(wall).is(BlockTags.BASE_STONE_OVERWORLD)) level.setBlock(wall, hardened, 2);
        if (size < 0.2f)
        {
            replace(level, pos, spike.setValue(StoneSpike.PART, StoneSpike.Part.MIDDLE), true);
            replace(level, pos.relative(direction), spike.setValue(StoneSpike.PART, StoneSpike.Part.TIP), true);
        }
        else if (size < 0.7f)
        {
            replace(level, pos, spike.setValue(StoneSpike.PART, StoneSpike.Part.BASE), true);
            replace(level, pos.relative(direction), spike.setValue(StoneSpike.PART, StoneSpike.Part.MIDDLE), true);
            replace(level, pos.relative(direction, 2), spike.setValue(StoneSpike.PART, StoneSpike.Part.TIP), true);
        }
        else
        {
            replace(level, pos, hardened, false);
            replace(level, pos.relative(direction), spike.setValue(StoneSpike.PART, StoneSpike.Part.BASE), true);
            replace(level, pos.relative(direction, 2), spike.setValue(StoneSpike.PART, StoneSpike.Part.MIDDLE), true);
            replace(level, pos.relative(direction, 3), spike.setValue(StoneSpike.PART, StoneSpike.Part.TIP), true);
        }
    }

    private static void large(WorldGenLevel level, BlockPos pos, BlockState spike, BlockState hardened, Direction direction, RandomSource random)
    {
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        final int height = 6 + random.nextInt(11), radius = 2 + random.nextInt(1);
        int maxHeight = 0;
        for (int y = -3; y <= height; y++)
        {
            float radiusSquared = radius * (1 - 1.5f * Math.abs(y) / height);
            if (radiusSquared < 0) continue;
            radiusSquared *= radiusSquared;
            for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++)
            {
                cursor.set(pos).move(x, y * direction.getStepY(), z);
                final float distance = (x*x + z*z) / radiusSquared;
                if (distance < 0.7)
                {
                    replace(level, cursor, hardened, false);
                    if (x == 0 && z == 0) maxHeight = y;
                }
                else if (distance < 0.85 && random.nextBoolean())
                {
                    if (level.getBlockState(cursor.offset(0, -direction.getStepY(), 0)) == hardened) replace(level, cursor, hardened, false);
                }
                else if (distance < 1 && random.nextInt(3) == 0 && y > 0) small(level, cursor, spike, hardened, direction, random.nextFloat());
            }
        }
        cursor.set(pos).move(direction, maxHeight - 1);
        small(level, cursor, spike, hardened, direction, 1f);
    }

    private static void replace(WorldGenLevel level, BlockPos pos, BlockState state, boolean fill)
    {
        if (!level.isInsideBuildHeight(pos.getY())) return;
        final Block block = level.getBlockState(pos).getBlock();
        if (block == Blocks.CAVE_AIR) level.setBlock(pos, state, 3);
        else if (block == Blocks.WATER || block == RiverWater.RIVER_BLOCK || block == RiverWater.SALT_BLOCK || block == Blocks.LAVA)
        {
            if (fill)
            {
                final StoneFluidBlock.Content content = block == Blocks.LAVA ? StoneFluidBlock.Content.LAVA
                    : block == RiverWater.SALT_BLOCK ? StoneFluidBlock.Content.SALT_WATER : StoneFluidBlock.Content.WATER;
                state = state.setValue(StoneFluidBlock.FLUID, content);
            }
            level.setBlock(pos, state, 3);
        }
    }

    private static void column(WorldGenLevel level, BlockPos pos, RandomSource random, GeologyRegion region)
    {
        final float amp = Mth.nextFloat(random, 0.25f, 0.6f);
        final float offset = Mth.nextInt(random, 1, 5);
        final float period = Mth.nextFloat(random, 0.4f, 0.6f);
        if (!level.getBlockState(pos.below()).is(BlockTags.BASE_STONE_OVERWORLD)) return;
        final ChunkAccess chunk = level.getChunk(pos);
        final int minY = level.getMinY(), maxY = level.getMaxY();
        final int top = GeneratedChunkData.surfaceHeight(chunk, pos.getX(), pos.getZ())
            .orElseGet(() -> level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, pos.getX(), pos.getZ()));
        final GeologyLayers.Rock[] rocks = region.layers.column(region, pos.getX(), pos.getZ(), top, minY, maxY);
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = pos.getY(); y <= maxY; y++)
        {
            final BlockState hardened = rocks[y - minY].hardened();
            final int radius = (int) (amp * LegacyWorldgenMath.sin(period * y + offset) + 2);
            for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++)
                if (x*x + z*z < radius*radius) level.setBlock(cursor.set(pos.getX()+x,y,pos.getZ()+z), hardened, 3);
            final BlockState next = level.getBlockState(cursor.set(pos.getX(), y+1, pos.getZ()));
            if (!next.is(Blocks.CAVE_AIR) && !next.is(Blocks.LAVA)) return;
        }
    }

    private static boolean thin(WorldGenLevel level, BlockPos origin, RandomSource random, JsonObject config)
    {
        final BlockState spike = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(config.get("state").getAsString())).orElseThrow().defaultBlockState();
        final int radius = config.get("radius").getAsInt(), tries = config.get("tries").getAsInt();
        final int minHeight = config.get("min_height").getAsInt(), maxHeight = config.get("max_height").getAsInt();
        final boolean underwater = config.get("allow_underwater").getAsBoolean();
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean placed = false;
        for (int attempt = 0; attempt < tries; attempt++)
        {
            pos.set(origin.getX() + random.nextInt(radius) - random.nextInt(radius), origin.getY() + random.nextInt(radius) - random.nextInt(radius), origin.getZ() + random.nextInt(radius) - random.nextInt(radius));
            for (int i = 0; i < 7; i++) { pos.move(0,1,0); if (!empty(level.getBlockState(pos),underwater)) { pos.move(0,-1,0); break; } }
            pos.move(0,1,0);
            final BlockState above = level.getBlockState(pos);
            if (above.is(spike.getBlock()) || (!underwater && above.is(BlockTags.ICE))) continue;
            pos.move(0,-1,0);
            if (!thinBlock(level, pos, spike, underwater)) continue;
            final int height = minHeight == maxHeight ? minHeight : minHeight + random.nextInt(maxHeight - minHeight);
            for (int i = 0; i < height; i++) { pos.move(0,-1,0); if (!thinBlock(level,pos,spike,underwater)) { pos.move(0,1,0); break; } }
            BlockState last = level.getBlockState(pos);
            if (last.is(spike.getBlock()))
            {
                final var tip = (BooleanProperty) last.getBlock().getStateDefinition().getProperty("tip");
                level.setBlock(pos,last.setValue(tip,true),2);
                placed = true;
            }
        }
        return placed;
    }

    private static boolean empty(BlockState state, boolean underwater)
    { return state.isAir() || underwater && !state.getFluidState().isEmpty() && state.getBlock() == state.getFluidState().getType().defaultFluidState().createLegacyBlock().getBlock(); }
    private static boolean thinBlock(WorldGenLevel level, BlockPos pos, BlockState spike, boolean underwater)
    {
        final BlockState current = level.getBlockState(pos);
        if (!empty(current,underwater) || !spike.canSurvive(level,pos)) return false;
        final BlockState filled = GroundFluidBlock.withPlacementFluid(spike,current.getFluidState());
        return filled != null && level.setBlock(pos,filled,2);
    }

    private static final class Icicle extends GroundFluidBlock
    {
        private static final BooleanProperty TIP = BooleanProperty.create("tip");
        private static final TagKey<net.minecraft.world.item.Item> HAMMERS = TagKey.create(Registries.ITEM, Identifier.parse("c:tools/hammer"));
        Icicle(Properties p) { super(p.mapColor(MapColor.ICE).pushReaction(PushReaction.POPPED).noLootTable().strength(0.4f).sound(BlockSoundSets.GLASS).noOcclusion()); registerDefaultState(defaultBlockState().setValue(TIP,false).setValue(FLUID,Content.EMPTY)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(TIP,FLUID); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(TIP,true); }
        @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p) { BlockPos above=p.above(); return l.getBlockState(above).is(this) || l.getBlockState(above).isFaceSturdy(l,above,Direction.DOWN); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return s.getValue(TIP) ? Shapes.or(box(2,5,2,14,16,14),box(4,2,4,12,5,12)) : box(2,0,2,14,16,14); }
        @Override protected BlockState updateShape(BlockState s, LevelReader l, ScheduledTickAccess t, BlockPos p, Direction d, BlockPos n, BlockState other, RandomSource r)
        { if (!s.getFluidState().isEmpty()) t.scheduleTick(p,s.getFluidState().getType(),s.getFluidState().getType().getTickDelay(l)); if (!s.canSurvive(l,p)) t.scheduleTick(p,this,1); return d==Direction.DOWN ? s.setValue(TIP,!other.is(this)) : s; }
        @Override protected void tick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) { if (!s.canSurvive(l,p)) l.destroyBlock(p,true); }
        @Override protected void onProjectileHit(Level l, BlockState s, BlockHitResult h, Projectile projectile) { if (l instanceof ServerLevel server && projectile.mayInteract(server,h.getBlockPos()) && projectile.getType().builtInRegistryHolder().is(EntityTypeTags.IMPACT_PROJECTILES)) l.destroyBlock(h.getBlockPos(),false,projectile); }
        @Override protected void attack(BlockState s, Level l, BlockPos p, Player player)
        { if (player.getMainHandItem().is(HAMMERS) || player.getMainHandItem().is(ItemTags.SWORDS)) for (BlockPos near : BlockPos.betweenClosed(p.offset(-2,-2,-2),p.offset(2,2,2))) if (l.getBlockState(near).is(this)) l.destroyBlock(near,true); }
    }
}

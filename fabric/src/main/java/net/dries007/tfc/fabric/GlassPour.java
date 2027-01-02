/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.nbt.Tag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Original brass basin and pouring table operations, including cooling and 16-sheet spread. */
final class GlassPour
{
    static final TagKey<Block> BASIN = TagKey.create(Registries.BLOCK, LFC.id("glass_basin_blocks"));
    private static final TagKey<Block> SOLID_TOP = TagKey.create(Registries.BLOCK, LFC.id("solid_top_face"));
    static final TagKey<Block> TABLE = TagKey.create(Registries.BLOCK, LFC.id("glass_pouring_table"));
    static BlockEntityType<Data> basinType, hotType;
    static Block basin, hot;

    static void register()
    {
        LFC.block("poured_glass", Poured::new);
        for (DyeColor color : DyeColor.values()) LFC.block(color.getSerializedName() + "_poured_glass", Poured::new);
        basin = LFC.blockOnly("glass_basin", Basin::new);
        hot = LFC.blockOnly("hot_poured_glass", p -> new Hot(p, false));
        basinType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("glass_basin"),
            FabricBlockEntityTypeBuilder.create((pos, state) -> new Data(pos, state, true), basin).build());
        hotType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("hot_poured_glass"),
            FabricBlockEntityTypeBuilder.create((pos, state) -> new Data(pos, state, false), hot).build());
    }

    static boolean supported(LevelReader level, BlockPos pos)
    {
        BlockPos below = pos.below(); BlockState support = level.getBlockState(below);
        return support.isFaceSturdy(level, below, Direction.UP) || support.is(SOLID_TOP);
    }

    static boolean validBasin(Level level, BlockPos center)
    {
        if (!level.getBlockState(center).isAir()) return false;
        for (Direction d : Direction.values()) if (d != Direction.UP && !level.getBlockState(center.relative(d)).is(BASIN)) return false;
        return true;
    }

    static boolean pour(ServerLevel level, BlockPos pos, ItemStack result, boolean intoBasin)
    {
        if (!(result.getItem() instanceof BlockItem blockItem)) return false;
        if (intoBasin ? !validBasin(level, pos) : !level.getBlockState(pos).isAir() || !level.getBlockState(pos.below()).is(TABLE)) return false;
        if (!level.setBlockAndUpdate(pos, (intoBasin ? basin : hot).defaultBlockState())) return false;
        if (!(level.getBlockEntity(pos) instanceof Data data)) { level.removeBlock(pos, false); return false; }
        data.contents = blockItem.getBlock().defaultBlockState();
        data.created = CalendarSystem.playerTicks(level);
        data.animation = 0;
        data.initialized = intoBasin;
        data.sync();
        return true;
    }

    static final class Poured extends Block
    {
        static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 1, 16);
        Poured(Properties p) { super(p.strength(.3f).sound(BlockSoundSets.GLASS).noOcclusion().requiresCorrectToolForDrops().pushReaction(PushReaction.POPPED)); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
        @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p) { return supported(l, p); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return canSurvive(defaultBlockState(), c.getLevel(), c.getClickedPos()) ? defaultBlockState() : null; }
        @Override protected BlockState updateShape(BlockState s, LevelReader l, ScheduledTickAccess t, BlockPos p, Direction d, BlockPos n, BlockState neighbor, RandomSource r)
        { return d == Direction.DOWN && !canSurvive(s, l, p) ? Blocks.AIR.defaultBlockState() : s; }
    }
    static class Hot extends BaseEntityBlock
    {
        static final BooleanProperty FLAT = BooleanProperty.create("flat");
        private final boolean basin;
        Hot(Properties p, boolean basin)
        {
            super((basin ? p.dynamicShape() : p).strength(.3f).sound(BlockSoundSets.GLASS).noOcclusion().lightLevel(s -> 10).pushReaction(PushReaction.POPPED));
            this.basin = basin;
            if (!basin) registerDefaultState(defaultBlockState().setValue(FLAT, false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FLAT); }
        @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
        @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new Data(p, s, basin); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> actual)
        { return createTickerHelper(actual, basin ? basinType : hotType, Data::tick); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c)
        {
            if (basin)
            {
                // The glass rises for three seconds until it fills the basin
                final int ticks = l.getBlockEntity(p) instanceof Data data && data.initialized ? data.animation : 0;
                return Block.box(0, 0, 0, 16, 1 + Math.min(15, ticks / 4), 16);
            }
            return s.getValue(FLAT) ? Block.box(0, 0, 0, 16, 1, 16) : Block.box(4, 0, 4, 12, 8, 12);
        }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            return basin || supported(level, pos);
        }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction side, BlockPos neighbor, BlockState neighborState, RandomSource random)
        {
            return side == Direction.DOWN && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, level, ticks, pos, side, neighbor, neighborState, random);
        }
        @Override protected InteractionResult useItemOn(ItemStack held, BlockState s, Level l, BlockPos p, Player player, InteractionHand hand, BlockHitResult hit)
        {
            if (!basin && !s.getValue(FLAT) && held.is(LFC.item("paddle")))
            {
                if (!(l.getBlockEntity(p) instanceof Data data)) return InteractionResult.PASS;
                if (!l.isClientSide())
                {
                    if (data.unresolvedState != null || data.contents.isAir()) return InteractionResult.PASS;
                    data.animation = 20; data.initialized = true; data.capacity = 15; data.sync();
                }
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        }
        @Override public void stepOn(Level l, BlockPos p, BlockState s, Entity e)
        { if (l instanceof ServerLevel server && e instanceof LivingEntity) e.hurtServer(server, e.damageSources().hotFloor(), 1f); super.stepOn(l,p,s,e); }
    }

    static final class Basin extends Hot
    {
        Basin(Properties p) { super(p, true); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { }
    }

    static final class Data extends BlockEntity
    {
        final boolean basin;
        BlockState contents = Blocks.AIR.defaultBlockState();
        Tag unresolvedState;
        int animation, capacity;
        boolean initialized, initial = true;
        private long created = -1;
        private boolean playerClock = true;
        long remaining(ServerLevel server)
        {
            if (unresolvedState != null || contents.isAir() || (!playerClock && created == -1)) return Long.MAX_VALUE;
            final long start = playerClock ? created : CalendarSystem.importCalendarTimer(server, created, 0, 4001L);
            return 4000L - (CalendarSystem.playerTicks(server) - start);
        }
        Data(BlockPos pos, BlockState state, boolean basin) { super(basin ? basinType : hotType, pos, state); this.basin = basin; }
        @Override public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries) { return saveCustomOnly(registries); }
        @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() { return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this); }
        private void sync()
        {
            setChanged();
            if (level instanceof ServerLevel server) server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
        static void tick(Level level, BlockPos pos, BlockState state, Data data)
        {
            if (level.isClientSide())
            {
                // The server decides what happens next. This only keeps the picture moving.
                if (!data.initialized) return;
                if (data.basin) data.animation++;
                else if (data.animation > 0) data.animation--;
                return;
            }
            if (!(level instanceof ServerLevel server)) return;
            if (data.basin)
            {
                if (data.initialized && data.animation++ > 100) data.cool(server, pos);
                return;
            }
            if (!data.initialized)
            {
                if (data.unresolvedState != null || data.contents.isAir()) return;
                if (!data.playerClock)
                {
                    if (data.created == -1) return;
                    data.created = CalendarSystem.importCalendarTimer(server, data.created, 0, 4001L);
                    data.playerClock = true;
                    data.setChanged();
                }
                if (data.remaining(server) < 0)
                {
                    server.destroyBlock(pos, false);
                    sound(server, pos, BuiltInRegistries.SOUND_EVENT.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("block.glass.break")));
                }
                return;
            }
            if (data.animation > 0) { --data.animation; return; }
            if (data.initial)
            {
                data.initial = false;
                if (data.capacity > 0 && data.unresolvedState == null && !data.contents.isAir()) data.spread(server, pos);
                data.capacity = 0;
                data.sync();
            }
            else data.cool(server, pos);
        }
        private void cool(ServerLevel level, BlockPos pos)
        {
            if (contents.isAir()) return; // Do not erase an unresolved legacy block state.
            level.setBlockAndUpdate(pos, contents);
            sound(level, pos, SoundEvents.FIRE_EXTINGUISH);
            final RandomSource random = level.getRandom();
            for (int i = random.nextIntBetweenInclusive(4, 10); i > 0; i--)
            {
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, pos.getX() + random.nextDouble(), pos.getY() + (basin ? 1.1 : .1),
                    pos.getZ() + random.nextDouble(), 0, random.nextDouble() * .01 - .005, random.nextDouble() * .01 - .005, random.nextDouble() * .01 - .005, 1);
            }
        }
        private static void sound(ServerLevel level, BlockPos pos, net.minecraft.sounds.SoundEvent sound)
        {
            level.playSound(null, pos, sound, SoundSource.BLOCKS, 1f + level.getRandom().nextFloat(), 1f + level.getRandom().nextFloat());
        }
        private void spread(ServerLevel level, BlockPos pos)
        {
            record Step(BlockPos pos, int cost) {}
            Map<BlockPos, Integer> seen = new Object2IntOpenHashMap<>(); Queue<Step> queue = new ArrayDeque<>();
            seen.put(pos, 0); queue.add(new Step(pos, 0));
            // Finish the distance ring containing the last available sheet before
            // ranking positions. Equal-distance entries use TFC's map iteration order.
            int remaining = capacity, lastRing = -1;
            while (!queue.isEmpty())
            {
                Step current = queue.remove();
                if (remaining-- > 0) lastRing = current.cost;
                else if (current.cost > lastRing) break;
                for (Direction side : Direction.Plane.HORIZONTAL)
                {
                    BlockPos next = current.pos.relative(side);
                    if (!seen.containsKey(next) && level.getBlockState(next).isAir() && level.getBlockState(next.below()).is(TABLE))
                    { seen.put(next, current.cost + 1); queue.add(new Step(next, current.cost + 1)); }
                }
            }
            List<Map.Entry<BlockPos,Integer>> targets = new ArrayList<>(seen.entrySet());
            targets.sort(Comparator.<Map.Entry<BlockPos,Integer>>comparingInt(Map.Entry::getValue).thenComparingDouble(e -> e.getKey().distSqr(pos)));
            for (Map.Entry<BlockPos,Integer> entry : targets.subList(0, Math.min(16, targets.size())))
            {
                BlockPos p = entry.getKey();
                if (!p.equals(pos)) level.setBlockAndUpdate(p, hot.defaultBlockState().setValue(Hot.FLAT, true));
                else level.setBlockAndUpdate(p, level.getBlockState(p).setValue(Hot.FLAT, true));
                if (level.getBlockEntity(p) instanceof Data side)
                { side.initial = false; side.animation = 40 + entry.getValue() * 10; side.initialized = true; side.capacity = 0; side.contents = contents; side.created = created; side.playerClock = playerClock; side.sync(); }
            }
        }
        @Override protected void loadAdditional(ValueInput in)
        {
            super.loadAdditional(in);
            String key = basin ? "glassState" : "internalState";
            // 26.4 permits bare block identifiers for propertyless states. Preserve
            // unknown string and compound forms without probing the wrong codec.
            var raw = in.read(key, PotteryLegacyComponents.RAW_TAG);
            var decoded = raw.flatMap(tag -> BlockState.CODEC.parse(in.lookup().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), tag).result());
            contents = decoded.orElse(Blocks.AIR.defaultBlockState());
            unresolvedState = decoded.isEmpty() ? raw.orElse(null) : null;
            animation = in.getIntOr("animationTicks", 0); capacity = in.getIntOr("capacity", 0);
            initialized = in.getBooleanOr("initialized", basin && !contents.isAir());
            initial = in.getBooleanOr("isInitialTransition", true); created = in.getLongOr("created", -1L);
            playerClock = in.getBooleanOr("playerClock", false);
        }
        @Override protected void saveAdditional(ValueOutput out)
        {
            super.saveAdditional(out);
            String key = basin ? "glassState" : "internalState";
            if (unresolvedState != null) out.store(key, PotteryLegacyComponents.RAW_TAG, unresolvedState);
            else out.store(key, BlockState.CODEC, contents);
            out.putInt("animationTicks", animation); out.putInt("capacity", capacity); out.putBoolean("initialized", initialized);
            out.putBoolean("isInitialTransition", initial); out.putLong("created", created);
            out.putBoolean("playerClock", playerClock);
        }
    }
}

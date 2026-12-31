/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

/** The free-standing steel anchor and its supported rope line. */
final class HeatingRope
{
    static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    static final BooleanProperty HAS_ROPE = BooleanProperty.create("has_rope"), ASCENDING = BooleanProperty.create("ascending");

    static final class Anchor extends StoneFluidBlock
    {
        Anchor(Properties p)
        {
            super(p.mapColor(MapColor.METAL).noOcclusion().forceSolidOn().randomTicks().strength(4f,10f).requiresCorrectToolForDrops().sound(BlockSoundSets.METAL));
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(HAS_ROPE, false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FLUID, FACING, HAS_ROPE); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            BlockState state = fillForPlacement(defaultBlockState(), context.getLevel().getFluidState(context.getClickedPos()));
            return state != null && state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
        }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        { BlockPos below = pos.below(); return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP, SupportType.CENTER); }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return box(6,0,6,10,16,10); }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            if (direction == Direction.DOWN && !state.canSurvive(level, pos)) return state.getFluidState().createLegacyBlock();
            if (!state.getFluidState().isEmpty()) ticks.scheduleTick(pos, state.getFluidState().getType(), state.getFluidState().getType().getTickDelay(level));
            return state.setValue(HAS_ROPE, attached(level, pos, state));
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
        {
            if (!state.getValue(HAS_ROPE)) return InteractionResult.PASS;
            if (level instanceof ServerLevel server) recall(server, pos, state, player);
            return InteractionResult.SUCCESS;
        }
        @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
        @Override protected BlockState mirror(BlockState state, Mirror mirror) { return state.setValue(FACING, mirror.mirror(state.getValue(FACING))); }
    }

    private static boolean rockAnchor(BlockState state)
    {
        var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id.getNamespace().equals(LFC.MOD_ID) && id.getPath().startsWith("rock/rope_anchor/") && state.hasProperty(FACING);
    }
    private static boolean anchor(BlockState state) { return state.getBlock() instanceof Anchor || rockAnchor(state); }
    private static boolean anchorSpike(LevelReader level, BlockPos pos, BlockState state)
    {
        return state.getBlock() instanceof StoneSpike && state.getValue(StoneSpike.PART)==StoneSpike.Part.TIP
            && level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP,SupportType.CENTER);
    }
    private static boolean line(BlockState state, Direction facing)
    { return (state.getBlock() instanceof Ground || state.getBlock() instanceof Hanging) && state.getValue(FACING) == facing; }
    private static boolean attached(LevelReader level, BlockPos pos, BlockState anchor)
    {
        Direction facing = anchor.getValue(FACING); BlockPos front = pos.relative(facing);
        if (!level.hasChunkAt(front)) return anchor.getValue(HAS_ROPE);
        return line(level.getBlockState(front), facing.getOpposite()) || line(level.getBlockState(front.below()), facing.getOpposite());
    }
    private static boolean sturdy(LevelReader level, BlockPos pos) { return !level.getBlockState(pos.below()).canBeReplaced(); }
    private static abstract class Segment extends Block
    {
        Segment(Properties p) { super(p.mapColor(MapColor.COLOR_BROWN).noOcclusion().strength(1f).sound(BlockSoundSets.WOOL)); }
        @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
        @Override protected BlockState mirror(BlockState state, Mirror mirror) { return state.setValue(FACING, mirror.mirror(state.getValue(FACING))); }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        { return state.canSurvive(level, pos) ? state : Blocks.AIR.defaultBlockState(); }
    }
    static final class Ground extends Segment
    {
        Ground(Properties p) { super(p); registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(ASCENDING, false)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, ASCENDING); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            Direction facing = state.getValue(FACING); BlockPos offset = pos.relative(facing);
            if (!level.hasChunkAt(offset)) return true;
            if (state.getValue(ASCENDING))
            {
                BlockState above = level.getBlockState(pos.above());
                if (above.getBlock() instanceof Hanging && above.getValue(FACING) == facing) return sturdy(level, pos);
                offset = offset.above();
            }
            BlockState other = level.getBlockState(offset);
            return sturdy(level, pos) && (other.getBlock() instanceof Ground && other.getValue(FACING) == facing
                || anchor(other) && other.getValue(FACING) == facing.getOpposite());
        }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c)
        {
            Direction facing = s.getValue(FACING);
            if (!s.getValue(ASCENDING)) return facing.getAxis() == Direction.Axis.X ? box(0,0,7,16,2,9) : box(7,0,0,9,2,16);
            VoxelShape shape = Shapes.empty();
            for (int i = 0; i < 8; i++)
            {
                int y = 2*i, offset = 2*i;
                VoxelShape part = switch (facing) {
                    case NORTH -> box(7,y,0,9,y+2,16-offset);
                    case SOUTH -> box(7,y,offset,9,y+2,16);
                    case EAST -> box(offset,y,7,16,y+2,9);
                    default -> box(0,y,7,16-offset,y+2,9);
                };
                shape = Shapes.or(shape, part);
            }
            return shape;
        }
    }
    static final class Hanging extends Segment
    {
        Hanging(Properties p) { super(p); registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            if (level.getBlockState(pos.above()).getBlock() instanceof Hanging) return true;
            Direction facing = state.getValue(FACING); BlockPos offset = pos.above().relative(facing);
            if (!level.hasChunkAt(offset)) return true;
            BlockState other = level.getBlockState(offset);
            return other.getBlock() instanceof Ground && other.getValue(FACING) == facing || anchor(other) && other.getValue(FACING) == facing.getOpposite();
        }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c)
        {
            return switch (s.getValue(FACING)) { case NORTH -> box(7,0,0,9,16,2); case SOUTH -> box(7,0,14,9,16,16); case EAST -> box(14,0,7,16,16,9); default -> box(0,0,7,2,16,9); };
        }
    }
    static final class ItemRope extends Item
    {
        ItemRope(Properties p) { super(p); }
        @Override public InteractionResult useOn(UseOnContext context)
        {
            Player player = context.getPlayer(); if (player == null || RopeKnot.heldBy(player) != null) return InteractionResult.PASS;
            BlockPos pos = context.getClickedPos();
            if (!canPlaceRopeOn(context.getLevel(), pos, context.getLevel().getBlockState(pos))) return InteractionResult.PASS;
            if (context.getLevel() instanceof ServerLevel level && RopeKnot.tie(level, pos.immutable(), player) != null)
            {
                level.gameEvent(player, net.minecraft.world.level.gameevent.GameEvent.BLOCK_ATTACH, pos); player.sendOverlayMessage(Component.translatable("tfc.tooltip.rope.throw_me"));
            }
            return InteractionResult.SUCCESS;
        }
        @Override public InteractionResult use(Level level, Player player, InteractionHand hand)
        {
            RopeKnot knot = RopeKnot.heldBy(player);
            if (knot == null) return InteractionResult.PASS;
            if (level instanceof ServerLevel server)
            {
                if (!player.isShiftKeyDown()) place(server, player, player.getItemInHand(hand), knot.getPos()); // Sneaking cancels the throw
                knot.discard();
            }
            return InteractionResult.CONSUME;
        }
    }
    static boolean canPlaceRopeOn(LevelReader level, BlockPos pos, BlockState state)
    { return state.getFluidState().isEmpty() && (state.getBlock() instanceof Anchor && !state.getValue(HAS_ROPE) || anchorSpike(level, pos, state)); }
    private static boolean open(BlockState s) { return s.canBeReplaced() && s.getFluidState().isEmpty(); }
    private static void place(ServerLevel level, Player player, ItemStack stack, BlockPos origin)
    {
        if (!level.hasChunkAt(origin)) return;
        BlockState anchor = level.getBlockState(origin);
        BlockState originalSpike = null;
        if (!anchor.getFluidState().isEmpty()) return;
        if (anchorSpike(level,origin,anchor))
        {
            var id=BuiltInRegistries.BLOCK.getKey(anchor.getBlock());
            if (!id.getNamespace().equals(LFC.MOD_ID) || !id.getPath().startsWith("rock/spike/")) return;
            var target=BuiltInRegistries.BLOCK.get(LFC.id("rock/rope_anchor/"+id.getPath().substring("rock/spike/".length())));
            if(target.isEmpty()) return;
            BlockState converted=target.get().value().defaultBlockState();
            converted=StoneFluidBlock.fillForPlacement(converted,anchor.getFluidState());
            if(converted==null || !rockAnchor(converted)) return;
            originalSpike=anchor;
            anchor=converted;
        }
        else if (!(anchor.getBlock() instanceof Anchor) || anchor.getValue(HAS_ROPE)) return;
        Direction dir = player.getDirection();
        BlockState hanging = LFC.block("hanging_rope").defaultBlockState().setValue(FACING, dir.getOpposite());
        BlockState ground = LFC.block("rope").defaultBlockState().setValue(FACING, dir.getOpposite()).setValue(ASCENDING, false);
        BlockState slope = ground.setValue(ASCENDING, true);
        anchor=anchor.setValue(FACING,dir);
        if(anchor.hasProperty(HAS_ROPE)) anchor=anchor.setValue(HAS_ROPE,true);
        level.setBlockAndUpdate(origin,anchor);
        BlockPos cursor = origin.relative(dir); boolean vertical = false; int placed = 0, count = stack.getCount();
        for (int i = 0; i < count && level.hasChunkAt(cursor) && open(level.getBlockState(cursor)); i++)
        {
            BlockState next;
            if (vertical)
            {
                next = open(level.getBlockState(cursor.below())) ? hanging : slope;
            }
            else if (open(level.getBlockState(cursor.below())))
            {
                cursor = cursor.below();
                next = open(level.getBlockState(cursor.below())) ? hanging : slope;
            }
            else next = ground;
            if (!next.canSurvive(level, cursor) || !level.setBlockAndUpdate(cursor, next)) break;
            placed++; if (!player.isCreative()) stack.shrink(1);
            vertical = next.getBlock() instanceof Hanging;
            cursor = vertical ? cursor.below() : cursor.relative(dir);
        }
        BlockState after=level.getBlockState(origin);
        if (placed==0 && originalSpike!=null && rockAnchor(after))
            level.setBlockAndUpdate(origin,originalSpike);
        else if (after.getBlock() instanceof Anchor)
            level.setBlockAndUpdate(origin,after.setValue(HAS_ROPE,placed>0));
        if (placed > 0) level.playSound(null, origin, SoundEvents.FISHING_BOBBER_THROW, SoundSource.BLOCKS, 1f, 1f);
    }
    static void recallRock(ServerLevel level, BlockPos origin, BlockState anchor, Player player)
    { recall(level,origin,anchor,player); }
    private static void recall(ServerLevel level, BlockPos origin, BlockState anchor, Player player)
    {
        Direction dir = anchor.getValue(FACING); BlockPos cursor = origin; BlockState current = anchor; List<BlockPos> positions = new ArrayList<>();
        while (positions.size() < 4096)
        {
            BlockPos next = current.getBlock() instanceof Hanging ? cursor.below() : cursor.relative(dir);
            if (!level.hasChunkAt(next)) break;
            BlockState state = level.getBlockState(next);
            if (!line(state, dir.getOpposite()) && !(current.getBlock() instanceof Hanging)) { next = next.below(); state = level.getBlockState(next); }
            if (!line(state, dir.getOpposite())) break;
            positions.add(next); cursor = next; current = state;
        }
        for (int i = positions.size()-1; i >= 0; i--)
        {
            if (level.destroyBlock(positions.get(i), false) && !player.isCreative())
                player.getInventory().placeItemBackInInventory(new ItemStack(LFC.item("rope")), Prediction.SERVER_ONLY);
        }
        if (level.getBlockState(origin).getBlock() instanceof Anchor) level.setBlockAndUpdate(origin, level.getBlockState(origin).setValue(HAS_ROPE, false));
    }
    private HeatingRope() {}
}

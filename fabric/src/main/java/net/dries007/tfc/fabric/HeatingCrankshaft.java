/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.dries007.tfc.fabric.rotation.Node;
import net.dries007.tfc.fabric.rotation.SinkNode;
import net.dries007.tfc.fabric.rotation.RotationNetworkManager;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class HeatingCrankshaft extends BaseEntityBlock
{
    enum Part implements StringRepresentable { BASE, SHAFT; public String getSerializedName() { return name().toLowerCase(Locale.ROOT); } }
    static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    static final TagKey<Item> STEEL_RODS = TagKey.create(Registries.ITEM, net.minecraft.resources.Identifier.fromNamespaceAndPath("c", "rods/steel"));
    static BlockEntityType<Data> type;
    HeatingCrankshaft(Properties p)
    {
        super(p.sound(BlockSoundSets.METAL).strength(3f).noOcclusion().pushReaction(PushReaction.POPPED));
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(PART, Part.BASE));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, PART); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getClockWise()); }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (state.getValue(PART) != Part.BASE || !stack.is(STEEL_RODS)) return InteractionResult.PASS;
        BlockPos next = pos.relative(state.getValue(FACING));
        BlockState other = level.getBlockState(next);
        if (!other.canBeReplaced() || !other.getFluidState().isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide() && level.setBlockAndUpdate(next, state.setValue(PART, Part.SHAFT)) && !player.isCreative()) stack.shrink(1);
        return InteractionResult.SUCCESS;
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        if (state.getValue(PART) == Part.SHAFT && direction == state.getValue(FACING).getOpposite())
            return neighbor.is(this) && neighbor.getValue(PART) == Part.BASE && neighbor.getValue(FACING) == state.getValue(FACING) ? state : Blocks.AIR.defaultBlockState();
        return state;
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        Direction facing = state.getValue(FACING);
        if (state.getValue(PART) == Part.SHAFT)
            return facing.getAxis() == Direction.Axis.X ? box(0,7,7,16,9,9) : box(7,7,0,9,9,16);
        VoxelShape base = facing.getAxis() == Direction.Axis.X ? box(4,0,0,12,2,16) : box(0,0,4,16,2,12);
        VoxelShape post = switch (facing) {
            case NORTH -> box(0,2,4,4,12,12); case SOUTH -> box(12,2,4,16,12,12);
            case EAST -> box(4,2,0,12,12,4); default -> box(4,2,12,12,12,16);
        };
        return Shapes.or(base, post);
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return state.setValue(FACING, mirror.mirror(state.getValue(FACING))); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Data(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual)
    { return level.isClientSide() ? null : createTickerHelper(actual, type, Data::tick); }
    static final class Data extends BlockEntity implements MechanicalPart
    {
        private final Node node;
        private boolean registered;
        private boolean visualConnected;
        private float visualAngle, visualSpeed;
        private long visualTick;
        long lastPushed;
        boolean justPushed;
        Data(BlockPos pos, BlockState state)
        {
            super(type, pos, state);
            node = new SinkNode(pos, state.getValue(FACING).getCounterClockWise()) {};
        }
        @Override public Node mechanicalNode() { return node; }
        @Override public void mechanicalLoad()
        {
            if (!registered && getBlockState().getValue(PART) == Part.BASE && level instanceof ServerLevel server)
                registered = RotationNetworkManager.get(server).add(node);
        }
        @Override public void mechanicalUnload()
        {
            if (registered && level instanceof ServerLevel server) RotationNetworkManager.get(server).remove(node);
            registered = false;
        }
        @Override public void setRemoved() { mechanicalUnload(); super.setRemoved(); }
        static void tick(Level level, BlockPos pos, BlockState state, Data data)
        {
            if (level instanceof ServerLevel server && state.getValue(PART) == Part.BASE)
            {
                data.mechanicalLoad();
                MechanicalCrankshaftDrive.tick(server, pos, state, data);
                var rotation = data.registered && data.node.isConnectedToNetwork() ? data.node.rotation() : null;
                boolean connected = rotation != null;
                long now = server.getGameTime();
                if (connected != data.visualConnected || (connected && now - data.visualTick >= 10))
                {
                    data.visualConnected = connected;
                    data.visualAngle = net.dries007.tfc.fabric.rotation.Rotation.angle(rotation, 0);
                    data.visualSpeed = rotation == null ? 0 : rotation.direction().getAxisDirection().getStep() * rotation.speed();
                    if (!Float.isFinite(data.visualAngle) || !Float.isFinite(data.visualSpeed)) { data.visualAngle = 0; data.visualSpeed = 0; }
                    data.visualTick = now;
                    server.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
                }
            }
        }
        float visualAngle(float partial)
        {
            if (level == null || !visualConnected) return 0;
            float elapsed = Math.clamp(level.getGameTime() - visualTick + partial, 0f, 30f);
            float result = (float) Math.IEEEremainder(visualAngle + visualSpeed * elapsed, 2 * Math.PI);
            return result < 0 ? result + net.minecraft.util.Mth.TWO_PI : result;
        }
        float inspectionSpeed() { return visualConnected ? Math.abs(visualSpeed) : 0; }
        boolean visualConnected() { return visualConnected; }
        @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() { return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this); }
        @Override public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries) { return saveCustomOnly(registries); }
        @Override protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput out)
        { super.saveAdditional(out); out.putLong("pushed", lastPushed); out.putBoolean("justPushed", justPushed); out.putBoolean("visualConnected", visualConnected); out.putFloat("visualAngle", visualAngle); out.putFloat("visualSpeed", visualSpeed); out.putLong("visualTick", visualTick); }
        @Override protected void loadAdditional(net.minecraft.world.level.storage.ValueInput in)
        { super.loadAdditional(in); lastPushed = in.getLongOr("pushed", 0); justPushed = in.getBooleanOr("justPushed", false); visualConnected = in.getBooleanOr("visualConnected", false); visualAngle = in.getFloatOr("visualAngle", 0); visualSpeed = in.getFloatOr("visualSpeed", 0); visualTick = in.getLongOr("visualTick", 0); }
    }
}

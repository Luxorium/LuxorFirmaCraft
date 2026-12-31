/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

final class Bellows extends BaseEntityBlock
{
    private static final SoundEvent BLOW = SoundEvent.createVariableRangeEvent(LFC.id("block.bellows.blow"));
    private static BlockEntityType<Data> type;

    static void register()
    {
        Registry.register(BuiltInRegistries.SOUND_EVENT, LFC.id("block.bellows.blow"), BLOW);
        Block block = LFC.block("bellows", Bellows::new);
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("bellows"), FabricBlockEntityTypeBuilder.create(Data::new, block).build());
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Data(pos, state); }
    @Override protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) { return net.minecraft.world.level.block.RenderShape.MODEL; }

    Bellows(Properties properties)
    {
        super(properties.strength(3f).sound(BlockSoundSets.WOOD).noOcclusion().dynamicShape().pushReaction(net.minecraft.world.level.material.PushReaction.POPPED));
        registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, net.minecraft.world.phys.shapes.CollisionContext context)
    {
        float width = level.getBlockEntity(pos) instanceof Data data ? 1f - data.extension(1) : .875f;
        Direction facing = state.getValue(HORIZONTAL_FACING);
        return net.minecraft.world.phys.shapes.Shapes.or(rotated(facing,0,0,0,16,16,2), rotated(facing,2,2,2,14,14,width*16), rotated(facing,0,0,width*16,16,16,width*16+2));
    }
    private static net.minecraft.world.phys.shapes.VoxelShape rotated(Direction d, double x1,double y1,double z1,double x2,double y2,double z2)
    {
        return switch (d) {
            case NORTH -> box(x1,y1,z1,x2,y2,z2);
            case EAST -> box(16-z2,y1,x1,16-z1,y2,x2);
            case SOUTH -> box(16-x2,y1,16-z2,16-x1,y2,16-z1);
            case WEST -> box(z1,y1,16-x2,z2,y2,16-x1);
            default -> throw new IllegalArgumentException("horizontal direction required");
        };
    }
    @Override public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual)
    { return level.isClientSide() ? null : createTickerHelper(actual, type, Data::tick); }
    @Override protected boolean isPathfindable(BlockState state, net.minecraft.world.level.pathfinder.PathComputationType type) { return false; }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        final Direction direction = context.getHorizontalDirection();
        final boolean shifting = context.getPlayer() != null && context.getPlayer().isShiftKeyDown();
        return defaultBlockState().setValue(HORIZONTAL_FACING, shifting ? direction : direction.getOpposite());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(HORIZONTAL_FACING);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        if (level instanceof ServerLevel server && level.mayInteract(player, pos))
        {
            if (!(level.getBlockEntity(pos) instanceof Data data)) return InteractionResult.PASS;
            if (server.getGameTime()-data.lastPushed<20 || data.hasCrank(server)) return InteractionResult.PASS;
            final BlockPos target = pos.relative(state.getValue(HORIZONTAL_FACING));
            boolean found = false, accepted = false;
            for (BlockPos candidate : new BlockPos[] { target, target.below() })
            {
                if (server.getBlockEntity(candidate) instanceof BellowsConsumer consumer)
                {
                    found = true;
                    if (consumer.canAcceptAir())
                    {
                        consumer.intakeAir(200);
                        accepted = true;
                    }
                }
            }
            if (found && !accepted) return InteractionResult.SUCCESS;
            data.pushed(server);
            state.updateNeighbourShapes(level, pos, UPDATE_CLIENTS);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        state.updateNeighbourShapes(level, pos, UPDATE_CLIENTS);
    }

    static final class Data extends BlockEntity
    {
        private long lastPushed;
        private boolean justPushed;
        Data(BlockPos pos, BlockState state) { super(type, pos, state); }
        static void tick(Level level, BlockPos pos, BlockState state, Data data)
        {
            if (!(level instanceof ServerLevel server)) return;
            if (data.justPushed && server.getGameTime()-data.lastPushed>=20) { data.justPushed=false; data.setChanged(); }
            if (data.extension(1) >= .625f) return;
            Direction direction = state.getValue(HORIZONTAL_FACING).getOpposite();
            var bounds = state.getShape(level, pos).bounds().move(pos);
            for (var entity : server.getEntities(null, bounds))
                if (entity.getPistonPushReaction() != net.minecraft.world.level.material.PushReaction.IGNORE_ENTITY)
                    entity.move(net.minecraft.world.entity.MoverType.SHULKER_BOX, new net.minecraft.world.phys.Vec3(.1*direction.getStepX(),0,.1*direction.getStepZ()));
        }
        void pushed(ServerLevel server)
        {
            lastPushed = server.getGameTime(); justPushed = true; setChanged();
            server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), UPDATE_CLIENTS);
            server.playSound(null,worldPosition,BLOW,SoundSource.BLOCKS,1f,1f);
        }
        boolean hasCrank(ServerLevel server)
        {
            Direction facing=getBlockState().getValue(HORIZONTAL_FACING);
            BlockPos shaftPos=worldPosition.relative(facing.getOpposite()), basePos=shaftPos.relative(facing.getOpposite());
            if (!server.hasChunkAt(shaftPos) || !server.hasChunkAt(basePos)) return false;
            BlockState shaft=server.getBlockState(shaftPos), base=server.getBlockState(basePos);
            return shaft.getBlock() instanceof HeatingCrankshaft && base.getBlock() instanceof HeatingCrankshaft
                && shaft.getValue(HeatingCrankshaft.PART)==HeatingCrankshaft.Part.SHAFT && base.getValue(HeatingCrankshaft.PART)==HeatingCrankshaft.Part.BASE
                && shaft.getValue(HeatingCrankshaft.FACING)==facing && base.getValue(HeatingCrankshaft.FACING)==facing
                && server.getBlockEntity(basePos) instanceof HeatingCrankshaft.Data;
        }
        float extension(float partial)
        {
            if (level == null) return .125f;
            Direction facing = getBlockState().getValue(HORIZONTAL_FACING);
            BlockPos shaftPos = worldPosition.relative(facing.getOpposite());
            BlockPos basePos = shaftPos.relative(facing.getOpposite());
            if (level.hasChunkAt(shaftPos) && level.hasChunkAt(basePos))
            {
                BlockState shaft = level.getBlockState(shaftPos), base = level.getBlockState(basePos);
                if (shaft.getBlock() instanceof HeatingCrankshaft && base.getBlock() instanceof HeatingCrankshaft
                    && shaft.getValue(HeatingCrankshaft.PART) == HeatingCrankshaft.Part.SHAFT
                    && base.getValue(HeatingCrankshaft.PART) == HeatingCrankshaft.Part.BASE
                    && shaft.getValue(HeatingCrankshaft.FACING) == facing && base.getValue(HeatingCrankshaft.FACING) == facing
                    && level.getBlockEntity(basePos) instanceof HeatingCrankshaft.Data crank)
                {
                    var rotation = level instanceof ServerLevel ? crank.mechanicalNode().rotation() : null;
                    if (level instanceof ServerLevel && rotation == null || !(level instanceof ServerLevel) && !crank.visualConnected()) return .125f;
                    float angle = level instanceof ServerLevel ? net.dries007.tfc.fabric.rotation.Rotation.angle(rotation, partial) : crank.visualAngle(partial);
                    if (facing == Direction.NORTH || facing == Direction.EAST) angle = net.minecraft.util.Mth.TWO_PI - angle;
                    angle = (angle + net.minecraft.util.Mth.PI) % net.minecraft.util.Mth.TWO_PI;
                    int q = Math.clamp((int)(angle / net.minecraft.util.Mth.HALF_PI), 0, 3);
                    float unit = q == 0 || q == 3 ? angle : q == 1 ? net.minecraft.util.Mth.PI - angle : angle - net.minecraft.util.Mth.PI;
                    float cb = .25f * net.minecraft.util.Mth.sin(unit), oc = .25f * net.minecraft.util.Mth.cos(unit);
                    float ch = net.minecraft.util.Mth.sqrt(.75f * .75f - cb * cb);
                    float length = 1.5f - ch + (q == 1 || q == 2 ? oc : -oc);
                    return Math.clamp(.125f + Math.max(0, 1f - length), .125f, .625f);
                }
            }
            float age = level.getGameTime() - lastPushed + partial;
            if (age >= 0 && age < 10) return .125f + age * .05f;
            if (age >= 10 && age < 20) return .125f + (20-age) * .05f;
            return .125f;
        }
        @Override protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput out)
        { super.saveAdditional(out); out.putLong("pushed", lastPushed); out.putBoolean("justPushed", justPushed); }
        @Override protected void loadAdditional(net.minecraft.world.level.storage.ValueInput in)
        { super.loadAdditional(in); lastPushed=in.getLongOr("pushed", 0); justPushed=in.getBooleanOr("justPushed", false); }
        @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() { return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this); }
        @Override public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries) { return saveCustomOnly(registries); }
    }
}

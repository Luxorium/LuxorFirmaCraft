/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;

final class MechanicalGearbox extends BaseEntityBlock
{
    private static final TagKey<Item> HAMMERS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/hammer"));
    MechanicalGearbox(Properties p)
    {
        super(p.mapColor(MapColor.WOOD).strength(2f).sound(BlockSoundSets.WOOD).noOcclusion());
        BlockState state = defaultBlockState(); for (Direction d : Direction.values()) state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), false); registerDefaultState(state);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { for (Direction d : Direction.values()) b.add(PipeBlock.PROPERTY_BY_DIRECTION.get(d)); }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (!stack.is(HAMMERS)) return InteractionResult.PASS;
        Direction d = player.isShiftKeyDown() ? hit.getDirection().getOpposite() : hit.getDirection();
        BooleanProperty property = PipeBlock.PROPERTY_BY_DIRECTION.get(d);
        BlockState next = state.cycle(property);
        boolean x = next.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(Direction.EAST)) || next.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(Direction.WEST));
        boolean y = next.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(Direction.UP)) || next.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(Direction.DOWN));
        boolean z = next.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(Direction.NORTH)) || next.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(Direction.SOUTH));
        if (!state.getValue(property) && x && y && z) return InteractionResult.FAIL;
        if (!level.isClientSide())
        {
            level.setBlockAndUpdate(pos, next);
            if (level.getBlockEntity(pos) instanceof Mechanical.Data data) data.reconfigure(next);
        }
        return InteractionResult.SUCCESS;
    }
    private BlockState transform(BlockState state, java.util.function.UnaryOperator<Direction> transform)
    {
        BlockState next = state;
        for (Direction d : Direction.values()) next = next.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(transform.apply(d)), state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d)));
        return next;
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return transform(state, rotation::rotate); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return transform(state, mirror::mirror); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Mechanical.Data(Mechanical.typeFor(Mechanical.Kind.GEARBOX), Mechanical.Kind.GEARBOX, pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type)
    { return level.isClientSide() ? null : createTickerHelper(type, Mechanical.typeFor(Mechanical.Kind.GEARBOX), Mechanical.Data::tick); }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    { if (level.getBlockEntity(pos) instanceof Mechanical.Data data && data.invalid()) level.destroyBlock(pos, true); }
}

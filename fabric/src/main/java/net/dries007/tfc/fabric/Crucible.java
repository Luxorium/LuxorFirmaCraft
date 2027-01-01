/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.util.RandomSource;

final class Crucible extends BaseEntityBlock implements net.dries007.tfc.fabric.common.component.size.IItemSize
{
    static final BooleanProperty NORTH = PipeBlock.NORTH, EAST = PipeBlock.EAST, SOUTH = PipeBlock.SOUTH, WEST = PipeBlock.WEST;
    private static final VoxelShape BASE = Shapes.or(box(3,0,3,13,2,13), box(1,1,1,15,16,3), box(1,1,13,15,16,15), box(13,1,1,15,16,15), box(1,1,1,3,16,15));
    static BlockEntityType<CrucibleData> type;
    static Block block;

    static void register()
    {
        CrucibleData.registerComponent();
        block = LFC.blockOnly("crucible", Crucible::new);
        LFC.item("crucible", p -> VesselTooltip.item(block, p.useBlockDescriptionPrefix(), VesselTooltip::forCrucible));
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("crucible"), FabricBlockEntityTypeBuilder.create(CrucibleData::new, block).build());
        FluidStorage.SIDED.registerForBlockEntity(CrucibleData::storage, type);
        ItemStorage.SIDED.registerForBlockEntity(CrucibleData::itemStorage, type);
        CrucibleMenu.register();
    }
    static void heat(ServerLevel level, BlockPos pos, float temperature)
    {
        if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof CrucibleData data) data.heatFromForge(temperature);
    }
    private Crucible(Properties p)
    {
        super(p.strength(3).sound(BlockSoundSets.STONE));
        registerDefaultState(defaultBlockState().setValue(NORTH,false).setValue(EAST,false).setValue(SOUTH,false).setValue(WEST,false));
    }
    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params)
    {
        final List<ItemStack> drops = new ArrayList<>(super.getDrops(state, params));
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof CrucibleData data && data.getLevel() instanceof ServerLevel server)
            ContainerLoot.transfer(drops, this, () -> data.crucibleItem(server));
        return drops;
    }

    @Override public net.dries007.tfc.fabric.common.component.size.Size getSize(ItemStack stack)
    { return net.dries007.tfc.fabric.common.component.size.Size.HUGE; }
    @Override public net.dries007.tfc.fabric.common.component.size.Weight getWeight(ItemStack stack)
    {
        var contents = stack.get(CrucibleData.CONTENTS);
        if (contents == null) return net.dries007.tfc.fabric.common.component.size.Weight.HEAVY;
        var fluid = contents.getCompound("fluid").orElse(null);
        var items = contents.getList("items").orElse(null);
        boolean occupied = fluid == null || items == null || fluid.getIntOr("amount", 0) > 0;
        if (items != null) for (var entry : items)
            if (!(entry instanceof net.minecraft.nbt.CompoundTag item) || !item.isEmpty()) { occupied = true; break; }
        return occupied ? net.dries007.tfc.fabric.common.component.size.Weight.VERY_HEAVY : net.dries007.tfc.fabric.common.component.size.Weight.HEAVY;
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(NORTH,EAST,SOUTH,WEST); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new CrucibleData(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type)
    { return level.isClientSide() ? null : createTickerHelper(type, Crucible.type, CrucibleData::tick); }
    private static BlockState connect(LevelReader level, BlockPos pos, BlockState state)
    {
        for (Direction side : Direction.Plane.HORIZONTAL)
        {
            BlockPos other=pos.relative(side);
            if (!level.hasChunkAt(other)) continue;
            boolean channel=BuiltInRegistries.BLOCK.getKey(level.getBlockState(other).getBlock()).equals(LFC.id("channel"));
            state=state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side),channel);
        }
        return state;
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return connect(context.getLevel(),context.getClickedPos(),defaultBlockState()); }
    @Override protected BlockState updateShape(BlockState s, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction d, BlockPos n, BlockState neighbor, RandomSource random)
    { return connect(level,pos,s); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter world, BlockPos p, CollisionContext context)
    {
        VoxelShape shape=BASE;
        if(s.getValue(NORTH)) shape=Shapes.or(shape,box(5,0,0,11,5,1));
        if(s.getValue(SOUTH)) shape=Shapes.or(shape,box(5,0,15,11,5,16));
        if(s.getValue(WEST)) shape=Shapes.or(shape,box(0,0,5,1,5,11));
        if(s.getValue(EAST)) shape=Shapes.or(shape,box(15,0,5,16,5,11));
        return shape;
    }
    @Override protected VoxelShape getInteractionShape(BlockState s, BlockGetter level, BlockPos pos) { return box(1,0,1,15,16,15); }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) { return interact(level,pos,player); }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState s, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    { return player.isShiftKeyDown() ? InteractionResult.PASS : interact(level,pos,player); }
    private InteractionResult interact(Level level, BlockPos pos, Player player)
    {
        if (player.isShiftKeyDown()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof CrucibleData data) CrucibleMenu.open(server,data);
        return InteractionResult.SUCCESS;
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side)
    { return level.getBlockEntity(pos) instanceof CrucibleData data && data.alloy.amount()>0 ? (int)Math.clamp((long)data.alloy.amount()*15/Math.max(1, CrucibleData.capacity()),1,15) : 0; }
}

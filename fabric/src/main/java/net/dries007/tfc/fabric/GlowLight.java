/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Invisible, temporary TFC light with legacy three-valued fluid state. */
final class GlowLight extends Block implements WoodWater
{
    static final IntegerProperty LEVEL=BlockStateProperties.LEVEL;
    GlowLight(Properties p)
    {
        super(p.mapColor(MapColor.NONE).replaceable().noCollision().noOcclusion().noLootTable().strength(-1,3600000.8f).lightLevel(s -> s.getValue(LEVEL)).randomTicks());
        registerDefaultState(defaultBlockState().setValue(LEVEL,15).setValue(FLUID,Content.EMPTY));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(LEVEL,FLUID); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    { return defaultBlockState().setValue(FLUID,WoodWater.of(context.getLevel().getFluidState(context.getClickedPos()))); }
    @Override protected void randomTick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
    { if(random.nextInt(20)==0) level.setBlockAndUpdate(pos,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()); }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
    { if(!level.isClientSide() && player.canUseGameMasterBlocks()) { level.setBlock(pos,state.cycle(LEVEL),2); return InteractionResult.SUCCESS; } return InteractionResult.CONSUME; }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) { return context.isHoldingItem(asItem()) ? Shapes.block() : Shapes.empty(); }
    @Override protected boolean propagatesSkylightDown(BlockState state) { return true; }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override protected float getShadeBrightness(BlockState state,BlockGetter level,BlockPos pos) { return 1f; }
    @Override protected FluidState getFluidState(BlockState state) { return WoodWater.fluid(state); }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction direction,BlockPos other,BlockState neighbor,RandomSource random)
    { FluidState fluid=state.getFluidState(); if(!fluid.isEmpty()) ticks.scheduleTick(pos,fluid.getType(),fluid.getType().getTickDelay(level)); return super.updateShape(state,level,ticks,pos,direction,other,neighbor,random); }
    @Override protected ItemStack getCloneItemStack(LevelReader level,BlockPos pos,BlockState state,boolean includeData)
    { return LightBlock.setLightOnStack(super.getCloneItemStack(level,pos,state,includeData),state.getValue(LEVEL)); }
}

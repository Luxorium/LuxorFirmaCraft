/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A rope tied to the tip of a particular rock spike; it is never a separate item. */
final class StoneRopeAnchor extends StoneFluidBlock
{
    static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    private final String rock;
    StoneRopeAnchor(Properties properties,String rock)
    {
        super(properties);
        this.rock=rock;
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(FACING,FLUID); }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter level,BlockPos pos,CollisionContext context) { return StoneSpike.Part.TIP.shape; }
    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos)
    { return level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP,SupportType.CENTER); }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction side,BlockPos other,BlockState neighbor,RandomSource random)
    {
        if(!state.getFluidState().isEmpty()) ticks.scheduleTick(pos,state.getFluidState().getType(),state.getFluidState().getType().getTickDelay(level));
        return side==Direction.DOWN && !state.canSurvive(level,pos) ? state.getFluidState().createLegacyBlock() : state;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
    {
        if(level instanceof ServerLevel server)
        {
            HeatingRope.recallRock(server,pos,state,player);
            BlockState spike=LFC.block("rock/spike/"+rock).defaultBlockState().setValue(StoneSpike.PART,StoneSpike.Part.TIP).setValue(FLUID,state.getValue(FLUID));
            level.setBlockAndUpdate(pos,spike);
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected ItemStack getCloneItemStack(LevelReader level,BlockPos pos,BlockState state,boolean includeData)
    { return new ItemStack(LFC.block("rock/spike/"+rock)); }
    @Override protected BlockState rotate(BlockState state,Rotation rotation) { return state.setValue(FACING,rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state,Mirror mirror) { return state.setValue(FACING,mirror.mirror(state.getValue(FACING))); }

    static BlockState forSpike(BlockState state)
    {
        if(!(state.getBlock() instanceof StoneSpike) || state.getValue(StoneSpike.PART)!=StoneSpike.Part.TIP) return null;
        Identifier id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if(id==null || !id.getNamespace().equals("tfc") || !id.getPath().startsWith("rock/spike/")) return null;
        String rock=id.getPath().substring("rock/spike/".length());
        if(!Stone.ROCKS.contains(rock)) return null;
        return LFC.block("rock/rope_anchor/"+rock).defaultBlockState().setValue(FLUID,state.getValue(FLUID));
    }
}

/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class ChiselDryingBrick extends Block implements EntityBlock
{
    static final IntegerProperty COUNT=IntegerProperty.create("count",1,4);
    static final BooleanProperty DRIED=BooleanProperty.create("dried");
    private static final VoxelShape[] SHAPES={Shapes.empty(),box(2,0,1,6,3,7),Shapes.or(box(2,0,1,6,3,7),box(10,0,1,14,3,7)),
        Shapes.or(box(2,0,1,6,3,7),box(10,0,1,14,3,7),box(2,0,9,6,3,15)),
        Shapes.or(box(2,0,1,6,3,7),box(10,0,1,14,3,7),box(2,0,9,6,3,15),box(10,0,9,14,3,15))};
    private final String soil;
    ChiselDryingBrick(Properties p,String soil)
    {
        super(p.mapColor(MapColor.DIRT).noCollision().noOcclusion().instabreak().sound(BlockSoundSets.STEM).randomTicks().pushReaction(PushReaction.POPPED));
        this.soil=soil; registerDefaultState(defaultBlockState().setValue(COUNT,1).setValue(DRIED,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(COUNT,DRIED); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new BerryTickCounter(pos,state); }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) { return SHAPES[state.getValue(COUNT)]; }
    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos) { return level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP); }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction direction,BlockPos neighborPos,BlockState neighbor,RandomSource random)
    { return direction==Direction.DOWN && !canSurvive(state,level,pos) ? Blocks.AIR.defaultBlockState() : state; }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        BlockState old=context.getLevel().getBlockState(context.getClickedPos());
        if(!old.getFluidState().isEmpty()) return null;
        if(old.is(this) && !old.getValue(DRIED) && old.getValue(COUNT)<4) return old.setValue(COUNT,old.getValue(COUNT)+1);
        return canSurvive(defaultBlockState(),context.getLevel(),context.getClickedPos()) ? defaultBlockState() : null;
    }
    @Override protected boolean canBeReplaced(BlockState state,BlockPlaceContext context)
    { return !context.isSecondaryUseActive() && context.getItemInHand().is(asItem()) && !state.getValue(DRIED) && state.getValue(COUNT)<4 || super.canBeReplaced(state,context); }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack)
    { if(level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof BerryTickCounter timer) timer.reset(server); }
    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
    {
        if(!player.isShiftKeyDown() && stack.is(asItem()) && !state.getValue(DRIED) && state.getValue(COUNT)<4)
        {
            if(level instanceof ServerLevel server)
            {
                level.setBlockAndUpdate(pos,state.setValue(COUNT,state.getValue(COUNT)+1));
                if(level.getBlockEntity(pos) instanceof BerryTickCounter timer) timer.reset(server);
                stack.consume(1,player);
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
    {
        if(!player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if(level instanceof ServerLevel)
        {
            ItemStack output=new ItemStack(state.getValue(DRIED) ? LFC.item("mud_brick/"+soil) : asItem());
            player.getInventory().placeItemBackInInventory(output,net.minecraft.util.Prediction.SERVER_ONLY);
            if(state.getValue(COUNT)>1) level.setBlockAndUpdate(pos,state.setValue(COUNT,state.getValue(COUNT)-1));
            else level.removeBlock(pos,false);
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected boolean isRandomlyTicking(BlockState state) { return !state.getValue(DRIED); }
    @Override protected void randomTick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
    { tick(state,level,pos,random); }
    @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
    {
        if(state.getValue(DRIED) || !(level.getBlockEntity(pos) instanceof BerryTickCounter timer)) return;
        if(level.isRainingAt(pos.above())) timer.reset(level);
        else if (TFCConfig.SERVER.mudBricksTicks.get() >= 0 && CalendarSystem.playerTicks(level) - timer.lastTick() > TFCConfig.SERVER.mudBricksTicks.get())
        {
            level.setBlockAndUpdate(pos,state.setValue(DRIED,true));
            for(Direction direction:Direction.Plane.HORIZONTAL)
            {
                BlockPos neighbor=pos.relative(direction);
                if(level.hasChunkAt(neighbor) && level.getBlockState(neighbor).getBlock() instanceof ChiselDryingBrick block)
                    level.scheduleTick(neighbor,block,1);
            }
        }
    }
}

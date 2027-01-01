/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class WoodToolRack extends Block implements EntityBlock, WoodWater
{
    static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    private static final TagKey<Item> TOOLS=TagKey.create(Registries.ITEM,LFC.id("usable_on_tool_rack"));
    static BlockEntityType<WoodStorageData> type;
    static void register(Iterable<String> species)
    {
        List<Block> blocks=new ArrayList<>();
        for (String wood:species) blocks.add(LFC.block("wood/tool_rack/"+wood,WoodToolRack::new));
        type=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("tool_rack"),FabricBlockEntityTypeBuilder.create((pos,state)->new WoodStorageData(type,pos,state),blocks.toArray(Block[]::new)).build());
    }
    private WoodToolRack(Properties p)
    { super(p.mapColor(MapColor.WOOD).strength(2).sound(BlockSoundSets.WOOD).noOcclusion().ignitedByLava()); registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(FLUID,Content.EMPTY)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(FACING,FLUID); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new WoodStorageData(type,pos,state); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        if(!context.replacingClickedOnBlock())
        {
            // A rack does not go on the front of the same kind of rack
            BlockState attached=context.getLevel().getBlockState(context.getClickedPos().relative(context.getClickedFace().getOpposite()));
            if(attached.is(this) && attached.getValue(FACING)==context.getClickedFace()) return null;
        }
        for(Direction direction:context.getNearestLookingDirections()) if(direction.getAxis().isHorizontal())
        {
            BlockState state=defaultBlockState().setValue(FACING,direction.getOpposite()).setValue(FLUID,WoodWater.of(context.getLevel().getFluidState(context.getClickedPos())));
            if(state.canSurvive(context.getLevel(),context.getClickedPos())) return state;
        }
        return null;
    }
    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos)
    { Direction facing=state.getValue(FACING); BlockPos wall=pos.relative(facing.getOpposite()); return level.getBlockState(wall).isFaceSturdy(level,wall,facing); }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction direction,BlockPos neighborPos,BlockState neighbor,RandomSource random)
    {
        if(direction==state.getValue(FACING).getOpposite() && !state.canSurvive(level,pos)) return state.getFluidState().createLegacyBlock();
        FluidState fluid=WoodWater.fluid(state); if(!fluid.isEmpty()) ticks.scheduleTick(pos,fluid.getType(),fluid.getType().getTickDelay(level)); return state;
    }
    @Override protected FluidState getFluidState(BlockState state) { return WoodWater.fluid(state); }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context)
    { return switch(state.getValue(FACING)) { case NORTH -> box(0,0,14,16,16,16); case SOUTH -> box(0,0,0,16,16,2); case WEST -> box(14,0,0,16,16,16); default -> box(0,0,0,2,16,16); }; }
    @Override protected BlockState rotate(BlockState state,Rotation rot) { return state.setValue(FACING,rot.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state,Mirror mirror) { return state.setValue(FACING,mirror.mirror(state.getValue(FACING))); }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) { return interact(state,level,pos,player,ItemStack.EMPTY,hit); }
    @Override protected InteractionResult useItemOn(ItemStack held,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit) { return interact(state,level,pos,player,held,hit); }
    private static InteractionResult interact(BlockState state,Level level,BlockPos pos,Player player,ItemStack held,BlockHitResult hit)
    {
        if (!player.mayBuild()) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel)) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof WoodStorageData data)) return InteractionResult.PASS;
        if(data.blocked()) { player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("tfc.fabric.recovery", state.getBlock().getName())); return InteractionResult.CONSUME; }
        double horizontal=state.getValue(FACING).getAxis()==Direction.Axis.Z ? hit.getLocation().x()-pos.getX() : hit.getLocation().z()-pos.getZ();
        int slot=(horizontal>0.5 ? 1:0)+(hit.getLocation().y()-pos.getY()<0.5 ? 2:0);
        boolean insert=held.is(TOOLS); ItemStack old=data.items.get(slot);
        if(!insert && old.isEmpty()) return InteractionResult.PASS;
        if (insert) TFCSounds.TOOL_RACK_PLACE.play(level, pos);
        data.items.set(slot,insert ? held.split(1) : ItemStack.EMPTY);
        if(!old.isEmpty()) player.getInventory().placeItemBackInInventory(old,Prediction.SERVER_ONLY);
        data.changed(); return InteractionResult.SUCCESS;
    }
    @Override protected List<ItemStack> getDrops(BlockState state,LootParams.Builder params) { return WoodShelf.preserve(super.getDrops(state,params),params,type,this); }
}

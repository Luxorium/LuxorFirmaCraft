/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class WoodSluice extends BaseEntityBlock
{
    static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    static final BooleanProperty UPPER=BooleanProperty.create("upper");
    static BlockEntityType<WoodSluiceData> type;
    private static final VoxelShape[][] SHAPES=new VoxelShape[2][4];
    static {
        for(Direction d:Direction.Plane.HORIZONTAL) for(int upper=0;upper<2;upper++) {
            double y=upper==1 ? 8 : 0;
            VoxelShape shape=Shapes.empty();
            double[][] slices={{0,2,1},{1,1,4},{4,4,5},{5,3,8},{8,6,9},{9,5,12},{12,8,13},{13,7,16}};
            for(double[] slice:slices) shape=Shapes.or(shape,rotated(d,0,0,slice[0],16,y+slice[1],slice[2]));
            SHAPES[upper][d.get2DDataValue()]=shape;
        }
    }
    private static VoxelShape rotated(Direction d,double x1,double y1,double z1,double x2,double y2,double z2) {
        return switch(d) { case NORTH -> box(x1,y1,z1,x2,y2,z2); case EAST -> box(16-z2,y1,x1,16-z1,y2,x2);
            case SOUTH -> box(16-x2,y1,16-z2,16-x1,y2,16-z1); case WEST -> box(z1,y1,16-x2,z2,y2,16-x1);
            default -> Shapes.empty(); };
    }
    static void register(Iterable<String> species)
    {
        List<Block> blocks=new ArrayList<>();
        for(String wood:species) { Block block=LFC.block("wood/sluice/"+wood,WoodSluice::new); blocks.add(block); FlammableBlockRegistry.getDefaultInstance().add(block,5,5); }
        type=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("sluice"),FabricBlockEntityTypeBuilder.create(WoodSluiceData::new,blocks.toArray(Block[]::new)).build());
    }
    private WoodSluice(Properties p) { super(p.mapColor(MapColor.WOOD).sound(BlockSoundSets.WOOD).strength(3).noOcclusion().ignitedByLava()); registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(UPPER,true)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(FACING,UPPER); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new WoodSluiceData(pos,state); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> actual)
    { return level.isClientSide() ? null : createTickerHelper(actual,type,WoodSluiceData::tick); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        Direction direction=context.getHorizontalDirection(); BlockPos pos=context.getClickedPos();
        return context.getLevel().getBlockState(pos.relative(direction)).canBeReplaced(context) ? defaultBlockState().setValue(FACING,direction) : null;
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity entity,ItemStack stack)
    { level.setBlockAndUpdate(pos.relative(state.getValue(FACING)),state.setValue(UPPER,false)); }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context)
    { return SHAPES[state.getValue(UPPER)?1:0][state.getValue(FACING).get2DDataValue()]; }
    @Override protected void entityInside(BlockState state,Level level,BlockPos pos,Entity entity,InsideBlockEffectApplier effects,boolean inside)
    { if(state.getValue(UPPER) && entity instanceof ItemEntity item) item.setDeltaMovement(0,0,0); super.entityInside(state,level,pos,entity,effects,inside); }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction direction,BlockPos adjacent,BlockState other,RandomSource random)
    {
        Direction neighbor=state.getValue(UPPER)?state.getValue(FACING):state.getValue(FACING).getOpposite();
        return direction==neighbor && (!other.is(this) || other.getValue(UPPER)==state.getValue(UPPER)) ? Blocks.AIR.defaultBlockState() : state;
    }
    @Override protected BlockState rotate(BlockState state,Rotation rotation) { return state.setValue(FACING,rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state,Mirror mirror) { return state.setValue(FACING,mirror.mirror(state.getValue(FACING))); }
    @Override protected List<ItemStack> getDrops(BlockState state,LootParams.Builder params)
    {
        List<ItemStack> drops=super.getDrops(state,params);
        if(params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof WoodSluiceData data && data.blocked() && data.getLevel()!=null)
            for(ItemStack stack:drops) if(stack.is(asItem())) {
                var out=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,data.getLevel().registryAccess()); data.saveCustomOnly(out);
                stack.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(type,out.buildResult()));
            }
        return drops;
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state,ServerLevel level,BlockPos pos,boolean moved)
    { WoodSluiceData.removeOutput(level,state,pos); super.affectNeighborsAfterRemoval(state,level,pos,moved); }
}

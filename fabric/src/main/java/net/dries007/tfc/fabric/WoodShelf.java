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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;
import net.dries007.tfc.fabric.common.component.size.Size;

final class WoodShelf extends Block implements EntityBlock
{
    static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    static final BooleanProperty[] SUPPORT = {BooleanProperty.create("item_0"), BooleanProperty.create("item_1"), BooleanProperty.create("item_2"), BooleanProperty.create("item_3")};
    static final VoxelShape[] QUARTERS = {box(8,0,8,16,1,16), box(0,0,8,8,1,16), box(8,0,0,16,1,8), box(0,0,0,8,1,8)};
    static final VoxelShape TOP = box(0,15,0,16,16,16), THICK_TOP = box(0,14,0,16,16,16);
    private final boolean thick;
    static BlockEntityType<WoodStorageData> type;
    static void register(Iterable<String> species)
    {
        List<Block> blocks = new ArrayList<>();
        for (String wood : species)
        {
            Block block = LFC.block("wood/shelf/" + wood, WoodShelf::new);
            FlammableBlockRegistry.getDefaultInstance().add(block, 5, 20); blocks.add(block);
        }
        blocks.add(LFC.block("fire_brick_shelf", p -> new WoodShelf(p,true)));
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("shelf"), FabricBlockEntityTypeBuilder.create((pos,state) -> new WoodStorageData(type,pos,state), blocks.toArray(Block[]::new)).build());
    }
    private WoodShelf(Properties p) { this(p,false); }
    private WoodShelf(Properties p,boolean thick)
    {
        super(thick ? p.mapColor(MapColor.COLOR_RED).sound(BlockSoundSets.STONE).strength(2.5f).noOcclusion()
            : p.mapColor(MapColor.WOOD).sound(BlockSoundSets.WOOD).strength(2.5f).noOcclusion().ignitedByLava());
        this.thick=thick;
        BlockState state = defaultBlockState().setValue(FACING,Direction.NORTH);
        for (BooleanProperty prop : SUPPORT) state = state.setValue(prop,true);
        registerDefaultState(state);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(FACING); b.add(SUPPORT); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new WoodStorageData(type,pos,state); }
    private static BlockState supported(LevelReader level, BlockPos pos, BlockState state)
    {
        BlockPos below = pos.below(); VoxelShape shape = level.getBlockState(below).getBlockSupportShape(level,below).getFaceShape(Direction.UP);
        for (int i=0;i<4;i++) state=state.setValue(SUPPORT[i],!Shapes.joinIsNotEmpty(shape,QUARTERS[i],BooleanOp.ONLY_SECOND));
        return state;
    }
    private static boolean all(BlockState state) { for (BooleanProperty p : SUPPORT) if (!state.getValue(p)) return false; return true; }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        for (Direction direction : context.getNearestLookingDirections()) if (direction.getAxis().isHorizontal())
        {
            BlockState state = supported(context.getLevel(),context.getClickedPos(),defaultBlockState().setValue(FACING,direction.getOpposite()));
            if (state.canSurvive(context.getLevel(),context.getClickedPos())) return state;
        }
        return null;
    }
    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos)
    { Direction wall=state.getValue(FACING); BlockPos target=pos.relative(wall); return level.getBlockState(target).isFaceSturdy(level,target,wall.getOpposite()); }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction dir,BlockPos otherPos,BlockState other,RandomSource random)
    {
        if (dir==state.getValue(FACING) && !state.canSurvive(level,pos)) return Blocks.AIR.defaultBlockState();
        BlockState next=supported(level,pos,state); if (next!=state) ticks.scheduleTick(pos,this,1); return next;
    }
    @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
    {
        if (!(level.getBlockEntity(pos) instanceof WoodStorageData data) || data.blocked()) return;
        if (data.large && !all(state)) { if (!data.items.getFirst().isEmpty()) Block.popResource(level,pos,data.items.getFirst().copyAndClear()); data.large=false; }
        else if (!data.large) for (int i=0;i<4;i++) if (!state.getValue(SUPPORT[i]) && !data.items.get(i).isEmpty()) Block.popResource(level,pos,data.items.get(i).copyAndClear());
        data.changed();
    }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext ctx)
    { VoxelShape shape=thick ? THICK_TOP : TOP; for (int i=0;i<4;i++) if (state.getValue(SUPPORT[i])) shape=Shapes.or(shape,QUARTERS[i]); return shape; }
    @Override protected VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext ctx) { return TOP; }
    @Override protected BlockState rotate(BlockState state,Rotation rot) { return state.setValue(FACING,rot.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state,Mirror mirror) { return state.setValue(FACING,mirror.mirror(state.getValue(FACING))); }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
    { return hit.getLocation().y()-pos.getY()<0.5 ? interact(level,pos,player,ItemStack.EMPTY,hit) : InteractionResult.PASS; }
    @Override protected InteractionResult useItemOn(ItemStack held,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
    {
        if (hit.getLocation().y()-pos.getY()<0.5) return hand==InteractionHand.MAIN_HAND ? interact(level,pos,player,held,hit) : InteractionResult.PASS;
        if (hit.getDirection()==Direction.UP && player instanceof ServerPlayer server && PotteryPlacedItem.placeOnShelf(server,hit,hand)) return InteractionResult.SUCCESS;
        return InteractionResult.PASS;
    }
    static boolean placeFromKey(ServerPlayer player,BlockHitResult hit)
    {
        BlockPos pos=hit.getBlockPos();
        if (!(player.level().getBlockState(pos).getBlock() instanceof WoodShelf) || hit.getLocation().y()-pos.getY()>=0.5) return false;
        interact(player.level(),pos,player,player.getMainHandItem(),hit); return true;
    }
    private static InteractionResult interact(Level level,BlockPos pos,Player player,ItemStack held,BlockHitResult hit)
    {
        if (!player.mayBuild()) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel) || !(level.getBlockEntity(pos) instanceof WoodStorageData data)) return InteractionResult.SUCCESS;
        if (data.blocked()) { player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("tfc.fabric.recovery", level.getBlockState(pos).getBlock().getName())); return InteractionResult.CONSUME; }
        int slot=(hit.getLocation().x()-pos.getX()<0.5 ? 1:0)+(hit.getLocation().z()-pos.getZ()<0.5 ? 2:0);
        if (held.isEmpty() || player.isShiftKeyDown())
        {
            if (data.large) slot=0;
            ItemStack item=data.items.set(slot,ItemStack.EMPTY);
            if (item.isEmpty()) return InteractionResult.PASS;
            player.getInventory().placeItemBackInInventory(item,Prediction.SERVER_ONLY); data.large=false; data.changed(); return InteractionResult.SUCCESS;
        }
        boolean large=!ItemSizeManager.get(held).getSize(held).isEqualOrSmallerThan(Size.LARGE);
        if (!ItemSizeManager.get(held).getSize(held).isEqualOrSmallerThan(Size.HUGE)) return InteractionResult.PASS;
        BlockState state=level.getBlockState(pos);
        if (!state.getValue(SUPPORT[slot])) return InteractionResult.PASS;
        if (large && all(state) && data.items.stream().allMatch(ItemStack::isEmpty)) slot=0;
        else if (large || data.large || !data.items.get(slot).isEmpty()) return InteractionResult.PASS;
        data.items.set(slot,held.consumeAndReturn(1,player)); data.rotations[slot]=Math.round(player.getYRot()/15f)*15f; data.large=large; data.changed(); return InteractionResult.SUCCESS;
    }
    static List<ItemStack> preserve(List<ItemStack> drops, LootParams.Builder params, BlockEntityType<WoodStorageData> type, Block block)
    {
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof WoodStorageData data && data.blocked() && data.getLevel()!=null)
            for (ItemStack stack : drops) if (stack.is(block.asItem()))
            {
                var output=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,data.getLevel().registryAccess()); data.saveCustomOnly(output);
                stack.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(type,output.buildResult()));
            }
        return drops;
    }
    @Override protected List<ItemStack> getDrops(BlockState state,LootParams.Builder params) { return preserve(super.getDrops(state,params),params,type,this); }
}

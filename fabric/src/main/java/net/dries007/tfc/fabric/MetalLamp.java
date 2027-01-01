/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorageUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class MetalLamp extends BaseEntityBlock
{
    static final BooleanProperty HANGING = BlockStateProperties.HANGING, LIT = BlockStateProperties.LIT, POWERED = BlockStateProperties.POWERED;
    static BlockEntityType<MetalLampData> type;
    private static final VoxelShape SHAPE = Shapes.or(box(5,0,5,11,7,11), box(6,7,6,10,9,10));
    private static final VoxelShape HANGING_SHAPE = Shapes.or(box(5,1,5,11,8,11), box(6,8,6,10,10,10));

    static void register(List<String> metals)
    {
        final List<Block> blocks = new ArrayList<>();
        for (String metal : metals)
        {
            final String id = "metal/lamp/" + metal;
            final Block block = LFC.blockOnly(id, p -> new MetalLamp(p.mapColor(MetalBlocks.color(metal))));
            final var item = LFC.item(id, p -> new MetalLampItem(block, p.rarity(Metals.rarity(metal)).useBlockDescriptionPrefix().stacksTo(1)));
            FluidStorage.ITEM.registerForItems((stack, context) -> new MetalLampItem.Storage(context, item), item);
            blocks.add(block);
        }
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("lamp"), FabricBlockEntityTypeBuilder.create(MetalLampData::new, blocks.toArray(Block[]::new)).build());
        FluidStorage.SIDED.registerForBlockEntity((data, side) -> data.tank, type);
    }
    private MetalLamp(Properties p)
    {
        super(p.strength(4,10).sound(BlockSoundSets.LANTERN).noOcclusion().randomTicks().pushReaction(PushReaction.POPPED).lightLevel(s -> s.getValue(LIT) ? 15 : 0));
        registerDefaultState(defaultBlockState().setValue(HANGING, false).setValue(LIT, false).setValue(POWERED, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(HANGING, LIT, POWERED); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new MetalLampData(pos, state); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return state.getValue(HANGING) ? HANGING_SHAPE : SHAPE; }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        for (Direction d : context.getNearestLookingDirections()) if (d.getAxis() == Direction.Axis.Y)
        {
            BlockState state = defaultBlockState().setValue(HANGING, d == Direction.UP).setValue(POWERED, context.getLevel().hasNeighborSignal(context.getClickedPos()));
            if (state.canSurvive(context.getLevel(), context.getClickedPos())) return state;
        }
        return null;
    }
    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        Direction support = state.getValue(HANGING) ? Direction.UP : Direction.DOWN;
        return Block.canSupportCenter(level, pos.relative(support), support.getOpposite());
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        Direction support = state.getValue(HANGING) ? Direction.UP : Direction.DOWN;
        return direction == support && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
    }
    @Override protected boolean isRandomlyTicking(BlockState state) { return state.getValue(LIT); }
    @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) { if (level.getBlockEntity(pos) instanceof MetalLampData data) data.consume(); }
    @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random)
    { if (state.getValue(LIT) && random.nextInt(6) == 0) level.addParticle(ParticleTypes.SMOKE, pos.getX()+0.5, pos.getY()+(state.getValue(HANGING) ? 0.625 : 0.6875), pos.getZ()+0.5, 0,0,0); }
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity entity, ItemStack stack)
    { if (level.getBlockEntity(pos) instanceof MetalLampData data) { data.readItem(stack); data.reset(); data.lightAfterFill(); } }
    static boolean light(ServerLevel level, BlockPos pos)
    {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof MetalLamp) || state.getValue(LIT) || !(level.getBlockEntity(pos) instanceof MetalLampData data) || data.fuel() == null) return false;
        data.reset(); level.setBlockAndUpdate(pos, state.setValue(LIT, true)); return true;
    }
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, Orientation orientation, boolean moved)
    {
        if (level.isClientSide()) return;
        boolean signal = level.hasNeighborSignal(pos);
        if (signal == state.getValue(POWERED)) return;
        if (signal != state.getValue(LIT) && level.getBlockEntity(pos) instanceof MetalLampData data)
        {
            if (!signal && state.getValue(LIT)) { data.consume(); level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1, 1); }
            state = level.getBlockState(pos).setValue(LIT, signal && data.fuel() != null); data.reset();
        }
        level.setBlockAndUpdate(pos, state.setValue(POWERED, signal));
    }
    @Override protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, net.minecraft.world.entity.projectile.Projectile projectile)
    {
        if (level instanceof ServerLevel server && projectile.mayInteract(server, hit.getBlockPos()) && projectile.getType().builtInRegistryHolder().is(net.minecraft.tags.EntityTypeTags.IMPACT_PROJECTILES))
        {
            server.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.GLASS.defaultBlockState()), projectile.getX(), projectile.getY(), projectile.getZ(), 10, 0, 0, 0, 0.15);
            level.destroyBlock(hit.getBlockPos(), true, projectile);
            if (state.getValue(LIT))
            {
                projectile.igniteForTicks(100);
                Direction direction = Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom());
                BlockPos fire = projectile.blockPosition();
                if (net.minecraft.world.level.block.BaseFireBlock.canBePlacedAt(level, fire, direction))
                    level.setBlockAndUpdate(fire, net.minecraft.world.level.block.BaseFireBlock.getState(level, fire));
            }
        }
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side)
    { return level.getBlockEntity(pos) instanceof MetalLampData data && data.amount() > 0 ? (int)Math.clamp(data.amount() * 15 / Math.max(1L, MetalLampData.capacity()), 1, 15) : 0; }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        if (player.isShiftKeyDown() && state.getValue(LIT) && level.getBlockEntity(pos) instanceof MetalLampData data)
        {
            if (!level.isClientSide()) { data.consume(); data.reset(); level.setBlockAndUpdate(pos, level.getBlockState(pos).setValue(LIT, false)); level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1, 1); }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (level.getBlockEntity(pos) instanceof MetalLampData data && level instanceof ServerLevel)
        {
            data.consume();
            if (FluidStorageUtil.interactWithFluidStorage(data.tank, player, hand))
            {
                final var fuel = data.fuel();
                if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer && fuel != null && fuel.burnRate() == -1
                    && level.getBlockState(pos).getValue(LIT)) StoneAdvancements.generic(serverPlayer, "lava_lamp");
                return InteractionResult.SUCCESS;
            }
        }
        // Keeps the player from dumping out their lamp fuel, or what they think is lamp fuel
        final var held = FluidStorage.ITEM.find(stack, ContainerItemContext.withConstant(stack));
        if (held != null) for (var view : held) if (!view.isResourceBlank() && view.getAmount() > 0) return InteractionResult.CONSUME;
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }
    @Override protected boolean isPathfindable(BlockState state, net.minecraft.world.level.pathfinder.PathComputationType kind) { return false; }
    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params)
    {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof MetalLampData data)
            for (ItemStack stack : drops) if (stack.is(asItem())) data.copyToItem(stack);
        return drops;
    }
    @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData)
    { ItemStack stack = super.getCloneItemStack(level, pos, state, includeData); if (level.getBlockEntity(pos) instanceof MetalLampData data) data.copyToItem(stack); return stack; }
}

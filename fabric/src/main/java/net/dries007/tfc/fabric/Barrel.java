/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorageUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;

final class Barrel extends BaseEntityBlock implements net.dries007.tfc.fabric.common.component.size.IItemSize
{
    static final EnumProperty<Direction> FACING = EnumProperty.create("facing", Direction.class, d -> d != Direction.DOWN);
    static final BooleanProperty SEALED = BooleanProperty.create("sealed"), RACK = BooleanProperty.create("rack"), POWERED = BooleanProperty.create("powered");
    static final DataComponentType<CompoundTag> LEGACY = DataComponentType.<CompoundTag>builder().persistent(CompoundTag.CODEC)
        .networkSynchronized(ByteBufCodecs.fromCodecWithRegistriesTrusted(CompoundTag.CODEC)).build();
    static BlockEntityType<BarrelData> type;
    private static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> STICKS = net.minecraft.tags.TagKey.create(
        net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.Identifier.fromNamespaceAndPath("c", "rods/wooden"));
    private static final VoxelShape UPRIGHT = box(2, 0, 2, 14, 16, 14);
    private static final VoxelShape OPEN = Shapes.join(UPRIGHT, box(3, 1, 3, 13, 16, 13), BooleanOp.ONLY_FIRST);
    private static final VoxelShape SIDE_X = box(0, 0, 2, 16, 12, 14), SIDE_Z = box(2, 0, 0, 14, 12, 16);
    static final VoxelShape RACK_SHAPE = Shapes.or(box(0, 0, 0, 2, 16, 2), box(14, 0, 14, 16, 16, 16),
        box(14, 0, 0, 16, 16, 2), box(0, 0, 14, 2, 16, 16), box(0, 14, 0, 16, 16, 16));

    static void register(Iterable<String> species)
    {
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LFC.id("barrel"), LEGACY);
        final Block rack = LFC.block("barrel_rack", p -> new BarrelRack(p.mapColor(MapColor.WOOD).strength(4f).sound(BlockSoundSets.WOOD).ignitedByLava()));
        FlammableBlockRegistry.getDefaultInstance().add(rack, 5, 20);
        final List<Block> blocks = new ArrayList<>();
        final List<net.minecraft.world.item.Item> items = new ArrayList<>();
        for (String wood : species)
        {
            final String path = "wood/barrel/" + wood;
            final Block block = LFC.blockOnly(path, Barrel::new);
            blocks.add(block);
            items.add(LFC.item(path, p -> new BarrelHeldItem(block, p.useBlockDescriptionPrefix())));
            FlammableBlockRegistry.getDefaultInstance().add(block, 5, 20);
        }
        BarrelHeldStorage.register(items);
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("barrel"),
            FabricBlockEntityTypeBuilder.create(BarrelData::new, blocks.toArray(Block[]::new)).build());
        FluidStorage.SIDED.registerForBlockEntity((data, direction) -> data.fluidStorage(direction), type);
        ItemStorage.SIDED.registerForBlockEntity(BarrelItemStorage::forSide, type);
        BarrelRecipes.register();
        BarrelMenu.register();
    }

    private Barrel(Properties p)
    {
        super(p.mapColor(MapColor.WOOD).strength(2.5f).sound(BlockSoundSets.WOOD).ignitedByLava().noOcclusion());
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP).setValue(SEALED, false).setValue(RACK, false).setValue(POWERED, false));
    }
    @Override public net.dries007.tfc.fabric.common.component.size.Size getSize(ItemStack stack)
    { return net.dries007.tfc.fabric.common.component.size.Size.HUGE; }
    @Override public net.dries007.tfc.fabric.common.component.size.Weight getWeight(ItemStack stack)
    {
        var state = stack.get(DataComponents.BLOCK_STATE);
        boolean sealed = stack.has(LEGACY) || state != null && Boolean.TRUE.equals(state.get(SEALED));
        return sealed ? net.dries007.tfc.fabric.common.component.size.Weight.VERY_HEAVY : net.dries007.tfc.fabric.common.component.size.Weight.HEAVY;
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, SEALED, RACK, POWERED); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        final BlockPos below = context.getClickedPos().below();
        if (!context.getLevel().getBlockState(below).isFaceSturdy(context.getLevel(), below, Direction.UP, SupportType.CENTER)) return null;
        final boolean rack = context.getLevel().getBlockState(context.getClickedPos()).getBlock() instanceof BarrelRack;
        final Direction facing = rack ? context.getHorizontalDirection().getOpposite()
            : context.getClickedFace() == Direction.DOWN ? Direction.UP : context.getClickedFace();
        return defaultBlockState().setValue(FACING, facing).setValue(RACK, rack).setValue(SEALED, context.getItemInHand().has(LEGACY))
            .setValue(POWERED, context.getLevel().hasNeighborSignal(context.getClickedPos()));
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        if (state.getValue(FACING) == Direction.UP) return state.getValue(SEALED) ? UPRIGHT : OPEN;
        final VoxelShape side = state.getValue(FACING).getAxis() == Direction.Axis.X ? SIDE_X : SIDE_Z;
        return state.getValue(RACK) ? Shapes.or(side, RACK_SHAPE) : side;
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side)
    {
        if (!(level.getBlockEntity(pos) instanceof BarrelData barrel)) return 0;
        return barrel.tank.getAmount() == 0 ? 0 : (int) Math.clamp(barrel.tank.getAmount() * 15 / (10 * net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.BUCKET), 1, 15);
    }
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, Orientation orientation, boolean moved)
    {
        if (level.isClientSide() || !TFCConfig.SERVER.barrelEnableRedstoneSeal.get() || !(level.getBlockEntity(pos) instanceof BarrelData barrel)) return;
        final boolean signal = level.hasNeighborSignal(pos);
        if (signal != state.getValue(POWERED))
        {
            final boolean changeSeal = barrel.canInteract() && signal != state.getValue(SEALED);
            level.setBlock(pos, state.setValue(POWERED, signal).setValue(SEALED, changeSeal ? signal : state.getValue(SEALED)), Block.UPDATE_ALL);
            if (changeSeal) barrel.sealChanged(signal);
        }
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BarrelData(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual)
    { return level.isClientSide() ? null : createTickerHelper(actual, type, BarrelData::tick); }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return state.setValue(FACING, mirror.mirror(state.getValue(FACING))); }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (!(level.getBlockEntity(pos) instanceof BarrelData barrel)) return InteractionResult.PASS;
        if (!barrel.canInteract()) return unavailable(player, state);
        if (stack.isEmpty() && player.isShiftKeyDown()) return sneak(level, pos, state, barrel, player, hit);
        if (stack.is(LFC.item("barrel_rack")) && state.getValue(FACING) != Direction.UP && !state.getValue(RACK))
        {
            if (!level.isClientSide())
            {
                level.setBlock(pos, state.setValue(RACK, true), Block.UPDATE_ALL);
                if (!player.isCreative()) stack.shrink(1);
                final var sounds = state.getSounds(level);
                sounds.placeSound().ifPresent(sound -> level.playSound(null, pos, sound.value(), SoundSource.BLOCKS, (sounds.volume() + 1) / 2, sounds.pitch() * 0.8f));
            }
            return InteractionResult.SUCCESS;
        }
        if (!state.getValue(SEALED) && level instanceof ServerLevel && FluidStorageUtil.interactWithFluidStorage(barrel.fluidStorage(null), player, hand)) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer server) BarrelMenu.open(server, barrel);
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        if (!(level.getBlockEntity(pos) instanceof BarrelData barrel)) return InteractionResult.PASS;
        if (!barrel.canInteract()) return unavailable(player, state);
        if (player.isShiftKeyDown()) return sneak(level, pos, state, barrel, player, hit);
        if (player instanceof ServerPlayer server) BarrelMenu.open(server, barrel);
        return InteractionResult.SUCCESS;
    }
    private static InteractionResult sneak(Level level, BlockPos pos, BlockState state, BarrelData barrel, Player player, BlockHitResult hit)
    {
        if (state.getValue(RACK) && level.getBlockState(pos.above()).isAir() && hit.getLocation().y - pos.getY() > 0.875)
        {
            if (!level.isClientSide())
            {
                level.setBlock(pos, state.setValue(RACK, false), Block.UPDATE_ALL);
                final ItemStack rack = new ItemStack(LFC.item("barrel_rack"));
                if (!player.getInventory().add(rack)) Block.popResource(level, pos, rack);
                woodSound(level, pos);
            }
            return InteractionResult.SUCCESS;
        }
        if (!level.isClientSide()) woodSound(level, pos);
        return toggle(level, pos, state, barrel);
    }
    private static void woodSound(Level level, BlockPos pos)
    {
        BuiltInRegistries.SOUND_EVENT.getOptional(net.minecraft.resources.Identifier.withDefaultNamespace("block.wood.place"))
            .ifPresent(sound -> level.playSound(null, pos, sound, SoundSource.BLOCKS, 1f, 0.85f));
    }
    private static InteractionResult unavailable(Player player, BlockState state)
    {
        if (player instanceof ServerPlayer server)
            server.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("tfc.fabric.recovery", state.getBlock().getName()));
        return InteractionResult.FAIL;
    }
    static InteractionResult toggle(Level level, BlockPos pos, BlockState state, BarrelData barrel)
    {
        if (!level.isClientSide())
        {
            if (!barrel.canInteract()) return InteractionResult.FAIL;
            final boolean sealed = !state.getValue(SEALED);
            level.setBlock(pos, state.setValue(SEALED, sealed), Block.UPDATE_ALL);
            barrel.sealChanged(sealed);
        }
        return InteractionResult.SUCCESS;
    }

    /** Tapping a sealed barrel with a stick gives a note that rises with how full it is. */
    @Override protected void attack(BlockState state, Level level, BlockPos pos, Player player)
    {
        if (level.isClientSide() || !state.getValue(SEALED) || !(level.getBlockEntity(pos) instanceof BarrelData barrel) || !player.getMainHandItem().is(STICKS)) return;
        final int note = net.minecraft.util.Mth.ceil((float) barrel.tank.getAmount() / Math.max(1L, BarrelData.capacity()) * 24);
        level.playSeededSound(null, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, SoundEvents.NOTE_BLOCK_BASEDRUM, SoundSource.RECORDS, 3,
            net.minecraft.world.level.block.NoteBlock.getPitchFromNote(Math.min(24, note)), level.getRandom().nextLong());
    }
    @Override protected BlockState updateShape(BlockState state, net.minecraft.world.level.LevelReader level, net.minecraft.world.level.ScheduledTickAccess ticks, BlockPos pos,
        Direction direction, BlockPos neighborPos, BlockState neighbor, net.minecraft.util.RandomSource random)
    {
        return state.getValue(FACING).getAxis().isHorizontal() && direction == Direction.DOWN && !neighbor.isFaceSturdy(level, neighborPos, Direction.UP, SupportType.CENTER)
            ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
    }
    @Override protected ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader level, BlockPos pos, BlockState state, boolean includeData)
    {
        return state.getValue(SEALED) && level.getBlockEntity(pos) instanceof BarrelData barrel && barrel.getLevel() != null
            ? filled(state, barrel) : super.getCloneItemStack(level, pos, state, includeData);
    }

    @Override public void destroy(LevelAccessor level, BlockPos pos, BlockState state)
    {
        super.destroy(level, pos, state);
        if (state.getValue(RACK) && level.getBlockState(pos).isAir())
        {
            final BlockState rack = LFC.block("barrel_rack").defaultBlockState();
            if (rack.canSurvive(level, pos)) level.setBlock(pos, rack, Block.UPDATE_ALL);
            else if (level instanceof ServerLevel server) Block.popResource(server, pos, new ItemStack(LFC.item("barrel_rack")));
        }
    }

    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params)
    {
        final List<ItemStack> drops = new ArrayList<>(super.getDrops(state, params));
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof BarrelData barrel && barrel.getLevel() != null)
        {
            if (state.getValue(SEALED) || !barrel.canInteract())
                ContainerLoot.transfer(drops, this, () -> filled(state, barrel));
            // A player leaves the rack standing, see destroy. Anything else takes the rack down too.
            if (state.getValue(RACK) && !(params.getOptionalParameter(LootContextParams.THIS_ENTITY) instanceof Player))
                drops.add(new ItemStack(LFC.item("barrel_rack")));
        }
        return drops;
    }
    private ItemStack filled(BlockState state, BarrelData barrel)
    {
        final ItemStack stack = new ItemStack(this);
        final TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, barrel.getLevel().registryAccess());
        barrel.saveCustomOnly(out);
        stack.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(type, out.buildResult()));
        stack.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(SEALED, state).with(FACING, state).with(RACK, false).with(POWERED, state));
        modifyWeight(stack);
        return stack;
    }
}

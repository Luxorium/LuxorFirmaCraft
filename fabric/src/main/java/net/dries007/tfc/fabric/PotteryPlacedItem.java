/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;

final class PotteryPlacedItem extends Block implements EntityBlock
{
    private static final BooleanProperty[] OCCUPIED = {BooleanProperty.create("item_0"), BooleanProperty.create("item_1"), BooleanProperty.create("item_2"), BooleanProperty.create("item_3")};
    private static final VoxelShape[] QUARTERS = {box(8,0,8,16,1,16), box(0,0,8,8,1,16), box(8,0,0,16,1,8), box(0,0,0,8,1,8)};
    static BlockEntityType<Data> type;
    record Place() implements CustomPacketPayload
    {
        static final Type<Place> TYPE = new Type<>(LFC.id("place_block"));
        static final StreamCodec<io.netty.buffer.ByteBuf, Place> CODEC = StreamCodec.unit(new Place());
        @Override public Type<Place> type() { return TYPE; }
    }
    static void register()
    {
        Block block = LFC.blockOnly("placed_item", PotteryPlacedItem::new);
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("placed_item"), FabricBlockEntityTypeBuilder.create(Data::new, block).build());
        LFC.item("placed_item", p -> new BlockItem(block, p.useBlockDescriptionPrefix()));
        PayloadTypeRegistry.serverboundPlay().register(Place.TYPE, Place.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Place.TYPE, (packet, context) -> placeSpecial(context.player()));
    }
    private PotteryPlacedItem(Properties properties)
    {
        super(properties.noOcclusion().strength(0).sound(BlockSoundSets.WOOD).noLootTable());
        BlockState state = defaultBlockState();
        for (BooleanProperty property : OCCUPIED) state = state.setValue(property, true);
        registerDefaultState(state);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(OCCUPIED); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Data(pos, state); }
    private static BlockState supported(LevelReader level, BlockPos pos, BlockState state)
    {
        final BlockPos below = pos.below();
        final VoxelShape support = level.getBlockState(below).getBlockSupportShape(level, below).getFaceShape(Direction.UP);
        for (int i = 0; i < 4; i++) state = state.setValue(OCCUPIED[i], !Shapes.joinIsNotEmpty(support, QUARTERS[i], BooleanOp.ONLY_SECOND));
        return state;
    }
    private static boolean anySupport(BlockState state)
    { for (BooleanProperty property : OCCUPIED) if (state.getValue(property)) return true; return false; }
    private static boolean allSupport(BlockState state)
    { for (BooleanProperty property : OCCUPIED) if (!state.getValue(property)) return false; return true; }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx)
    {
        VoxelShape shape = Shapes.empty();
        for (int i = 0; i < 4; i++) if (state.getValue(OCCUPIED[i])) shape = Shapes.or(shape, QUARTERS[i]);
        return shape;
    }
    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return Shapes.empty(); }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir, BlockPos otherPos, BlockState other, RandomSource random)
    {
        BlockState result = supported(level, pos, state);
        if (!anySupport(result)) return Blocks.AIR.defaultBlockState();
        if (result != state) ticks.scheduleTick(pos, this, 1);
        return result;
    }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (!(level.getBlockEntity(pos) instanceof Data data) || data.unresolved != null) return;
        if (data.large && !allSupport(state))
        {
            if (!data.items.getFirst().isEmpty()) Block.popResource(level, pos, data.items.getFirst().copyAndClear());
            data.large = false;
        }
        else if (!data.large)
            for (int i = 0; i < 4; i++) if (!state.getValue(OCCUPIED[i]) && !data.items.get(i).isEmpty()) Block.popResource(level, pos, data.items.get(i).copyAndClear());
        data.changed();
    }
    private static int selected(BlockHitResult hit, BlockPos pos)
    { return (hit.getLocation().x - pos.getX() < 0.5 ? 1 : 0) + (hit.getLocation().z - pos.getZ() < 0.5 ? 2 : 0); }
    private static void placeSpecial(ServerPlayer player)
    {
        if (!player.canInteractWithLevel() || !player.mayBuild()
            || !net.dries007.tfc.fabric.config.TFCConfig.SERVER.enablePlacingItems.get()) return;
        final ServerLevel level = player.level();
        final HitResult result = player.pick(Math.min(5.0, player.blockInteractionRange()), 1f, false);
        if (!(result instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        final BlockPos clicked = hit.getBlockPos();
        final ItemStack held = player.getMainHandItem();
        if (!level.hasChunkAt(clicked) || !player.isWithinBlockInteractionRange(clicked, 0) || !level.mayInteract(player, clicked)) return;
        if (ForgePile.placeFromKey(player, hit)) return;
        if (WoodShelf.placeFromKey(player, hit)) return;
        if (hit.getDirection() != Direction.UP) return;
        if (level.getBlockState(clicked).getBlock() instanceof PotteryPlacedItem existing)
        {
            existing.interact(level, clicked, player, held, hit, false);
            return;
        }
        placeOnShelf(player, hit, net.minecraft.world.InteractionHand.MAIN_HAND);
    }

    static boolean placeOnShelf(ServerPlayer player, BlockHitResult hit, net.minecraft.world.InteractionHand hand)
    {
        if (player.isSpectator() || !player.mayBuild() || hit.getDirection() != Direction.UP) return false;
        final ServerLevel level = player.level();
        final BlockPos clicked = hit.getBlockPos(), target = clicked.above();
        final ItemStack held = player.getItemInHand(hand);
        if (!player.isWithinBlockInteractionRange(clicked, 0) || !level.mayInteract(player, clicked)) return false;
        if (held.isEmpty() || !level.isEmptyBlock(target) || !level.mayInteract(player, target) || !player.mayUseItemAt(target, Direction.UP, held)) return false;
        final Block block = LFC.block("placed_item");
        final BlockState state = supported(level, target, block.defaultBlockState());
        int slot = selected(hit, target);
        boolean large = !ItemSizeManager.get(held).getSize(held).isEqualOrSmallerThan(TFCConfig.SERVER.maxPlacedItemSize.get());
        if (!state.getValue(OCCUPIED[slot]) || large && !allSupport(state) || large && !ItemSizeManager.get(held).getSize(held).isEqualOrSmallerThan(TFCConfig.SERVER.maxPlacedLargeItemSize.get())) return false;
        if (!level.setBlock(target, state, UPDATE_ALL)) return false;
        if (!(level.getBlockEntity(target) instanceof Data data)) { level.removeBlock(target, false); return false; }
        if (large) slot = 0;
        data.items.set(slot, held.consumeAndReturn(1, player));
        data.rotations[slot] = Math.round(player.getYRot() / 15f) * 15f;
        data.large = large;
        data.changed();
        return true;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    { return interact(level, pos, player, ItemStack.EMPTY, hit, true); }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    { return hand == InteractionHand.MAIN_HAND ? interact(level, pos, player, stack, hit, true) : InteractionResult.PASS; }
    private InteractionResult interact(Level level, BlockPos pos, Player player, ItemStack held, BlockHitResult hit, boolean allowKiln)
    {
        if (!player.mayBuild()) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server) || !(level.getBlockEntity(pos) instanceof Data data)) return InteractionResult.SUCCESS;
        if (data.unresolved != null)
        {
            player.sendOverlayMessage(Component.translatable("tfc.fabric.recovery", level.getBlockState(pos).getBlock().getName()));
            return InteractionResult.CONSUME;
        }
        if (allowKiln && !held.isEmpty() && !player.isShiftKeyDown() && PotteryKiln.convertPlaced(server, pos, data, held, player)) return InteractionResult.SUCCESS;
        int slot = data.large ? 0 : selected(hit, pos);
        if (held.isEmpty() || player.isShiftKeyDown())
        {
            ItemStack item = data.items.set(slot, ItemStack.EMPTY);
            if (!item.isEmpty()) player.getInventory().placeItemBackInInventory(item, Prediction.SERVER_ONLY);
            data.large = false;
            data.changed();
            return InteractionResult.SUCCESS;
        }
        boolean large = !ItemSizeManager.get(held).getSize(held).isEqualOrSmallerThan(TFCConfig.SERVER.maxPlacedItemSize.get());
        if (!getBlockStateForSupport(level, pos).getValue(OCCUPIED[slot]) || large && !ItemSizeManager.get(held).getSize(held).isEqualOrSmallerThan(TFCConfig.SERVER.maxPlacedLargeItemSize.get())) return InteractionResult.PASS;
        if (large && allSupport(level.getBlockState(pos)) && data.items.stream().allMatch(ItemStack::isEmpty)) slot = 0;
        else if (large || data.large || !data.items.get(slot).isEmpty()) return InteractionResult.PASS;
        data.items.set(slot, held.consumeAndReturn(1, player));
        data.rotations[slot] = Math.round(player.getYRot() / 15f) * 15f;
        data.large = large;
        data.changed();
        return InteractionResult.SUCCESS;
    }

    private static BlockState getBlockStateForSupport(Level level, BlockPos pos) { return supported(level, pos, level.getBlockState(pos)); }

    static final class Data extends BlockEntity
    {
        final NonNullList<ItemStack> items = NonNullList.withSize(4, ItemStack.EMPTY);
        final float[] rotations = new float[4];
        boolean large, transferring;
        CompoundTag unresolved;
        Data(BlockPos pos, BlockState state) { super(type, pos, state); }
        ItemStack displayed(int slot) { return items.get(slot); }
        void changed()
        {
            if (level == null) return;
            BlockState state = supported(level, worldPosition, getBlockState());
            if (items.stream().allMatch(ItemStack::isEmpty)) level.removeBlock(worldPosition, false);
            else
            {
                level.setBlockAndUpdate(worldPosition, state);
                level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_ALL);
            }
            setChanged();
        }
        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
        @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) { return saveCustomOnly(registries); }
        @Override protected void loadAdditional(ValueInput input)
        {
            super.loadAdditional(input);
            unresolved = PotterySavedInventory.load(input, "inventory", items);
            large = input.getBooleanOr("isHoldingLargeItem", false);
            for (int i = 0; i < 4; i++) rotations[i] = input.getFloatOr("rotation" + (i + 1), 0f);
        }
        @Override protected void saveAdditional(ValueOutput output)
        {
            super.saveAdditional(output);
            if (unresolved != null) output.store("inventory", CompoundTag.CODEC, unresolved);
            else { ValueOutput inventory = output.child("inventory"); inventory.putInt("Size", 4); ContainerHelper.saveAllItems(inventory, items); }
            output.putBoolean("isHoldingLargeItem", large);
            for (int i = 0; i < 4; i++) output.putFloat("rotation" + (i + 1), rotations[i]);
        }
        @Override public void preRemoveSideEffects(BlockPos pos, BlockState state)
        {
            super.preRemoveSideEffects(pos, state);
            if (transferring || !(level instanceof ServerLevel)) return;
            if (unresolved != null)
            {
                ItemStack recovery = new ItemStack(LFC.item("placed_item"));
                CompoundTag raw = new CompoundTag(); raw.put("inventory", unresolved.copy()); raw.putBoolean("isHoldingLargeItem", large);
                for (int i = 0; i < 4; i++) raw.putFloat("rotation" + (i + 1), rotations[i]);
                recovery.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(type, raw));
                Block.popResource(level, pos, recovery);
            }
            else for (ItemStack stack : items) if (!stack.isEmpty()) Block.popResource(level, pos, stack.copyAndClear());
        }
    }
}

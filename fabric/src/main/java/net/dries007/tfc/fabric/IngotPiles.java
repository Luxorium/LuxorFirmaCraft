/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Source-compatible ordered ingot storage, including opaque recovery of unknown stacks. */
final class IngotPiles
{
    static final IntegerProperty COUNT = IntegerProperty.create("count", 1, 64);
    static final IntegerProperty DOUBLE_COUNT = IntegerProperty.create("count", 1, 36);
    private static final TagKey<Item> INGOTS = TagKey.create(Registries.ITEM, net.minecraft.resources.Identifier.fromNamespaceAndPath("c", "ingots"));
    private static final TagKey<Item> DOUBLE_INGOTS = TagKey.create(Registries.ITEM, net.minecraft.resources.Identifier.fromNamespaceAndPath("c", "double_ingots"));
    static Block single, doubled; static Item singleRecovery, doubleRecovery;
    static BlockEntityType<Data> TYPE;

    static void register()
    {
        single = LFC.blockOnly("ingot_pile", Single::new);
        doubled = LFC.blockOnly("double_ingot_pile", Double::new);
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("ingot_pile"), FabricBlockEntityTypeBuilder.create(Data::new, single, doubled).build());
        singleRecovery = LFC.item("ingot_pile_recovery", p -> new BlockItem(single, p.stacksTo(1).overrideDescription("block.tfc.ingot_pile")));
        doubleRecovery = LFC.item("double_ingot_pile_recovery", p -> new BlockItem(doubled, p.stacksTo(1).overrideDescription("block.tfc.double_ingot_pile")));
        UseBlockCallback.EVENT.register(IngotPiles::place);
    }

    static InteractionResult place(Player player, Level level, InteractionHand hand, BlockHitResult hit)
    {
        final ItemStack held = player.getItemInHand(hand);
        if (!player.isShiftKeyDown() || !player.mayBuild() || held.isEmpty()) return InteractionResult.PASS;
        final boolean isDouble = held.is(DOUBLE_INGOTS);
        if (!isDouble && !held.is(INGOTS)) return InteractionResult.PASS;
        final Block pile = isDouble ? doubled : single;
        final IntegerProperty count = isDouble ? DOUBLE_COUNT : COUNT;
        final int maximum = isDouble ? 36 : 64;
        BlockPos pos = hit.getBlockPos(); BlockState state = level.getBlockState(pos);
        if (state.getBlock() == pile)
        {
            while (state.getBlock() == pile && state.getValue(count) == maximum)
            {
                if (level instanceof ServerLevel && (!(level.getBlockEntity(pos) instanceof Data full) || !full.ready())) return InteractionResult.FAIL;
                pos = pos.above(); state = level.getBlockState(pos);
            }
            if (state.getBlock() != pile && !state.isAir()) return InteractionResult.FAIL;
        }
        else
        {
            pos = state.canBeReplaced() ? pos : pos.relative(hit.getDirection());
            state = level.getBlockState(pos);
            if (!state.canBeReplaced()) return InteractionResult.PASS;
        }
        if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, hit.getDirection(), held)) return InteractionResult.FAIL;
        final boolean existing = state.getBlock() == pile;
        if (!existing)
        {
            BlockState next = pile.defaultBlockState();
            if (!next.canSurvive(level, pos) || !level.isUnobstructed(next, pos, CollisionContext.of(player))) return InteractionResult.FAIL;
            if (!(level instanceof ServerLevel)) return InteractionResult.SUCCESS;
            if (!level.setBlock(pos, next, Block.UPDATE_ALL)) return InteractionResult.FAIL;
        }
        else if (!(level instanceof ServerLevel)) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof Data data))
        {
            if (!existing) level.removeBlock(pos, false);
            return InteractionResult.FAIL;
        }
        if (existing && !data.ready()) return InteractionResult.FAIL;
        ItemStack entry = held.copyWithCount(1);
        if (!player.isCreative()) held.shrink(1);
        data.entries.add(entry);
        if (existing) level.setBlock(pos, state.setValue(count, state.getValue(count) + 1), Block.UPDATE_ALL);
        data.changed();
        final BlockPos placed = pos; final var sounds = pile.defaultBlockState().getSounds(level);
        sounds.placeSound().ifPresent(sound -> level.playSound(null, placed, sound.value(), SoundSource.BLOCKS, (sounds.volume() + 1) / 2, sounds.pitch() * 0.8f));
        return InteractionResult.SUCCESS;
    }

    abstract static class Pile extends BaseEntityBlock
    {
        Pile(Properties p) { super(p.strength(4, 60).sound(BlockSoundSets.METAL).noOcclusion().noLootTable()); registerDefaultState(defaultBlockState().setValue(count(), 1)); }
        abstract IntegerProperty count();
        abstract int layerSize();
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(count()); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Data(pos, state); }
        @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player)
        {
            if (player.isCreative() && level.getBlockEntity(pos) instanceof Data data && data.ready()) data.discard = true;
            return super.playerWillDestroy(level, pos, state, player);
        }
        @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData)
        {
            return level.getBlockEntity(pos) instanceof Data data && data.ready() ? data.entries.getFirst().copy() : ItemStack.EMPTY;
        }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
        { int layer = (state.getValue(count()) - 1) / layerSize() + 1; return box(.25, 0, .25, 15.75, 16.0 * layer / (this instanceof Double ? 6 : 8), 15.75); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        { BlockPos below = pos.below(); BlockState support = level.getBlockState(below); return support.isFaceSturdy(level, below, Direction.UP) || support.getBlock() == this; }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighbor, BlockState next, RandomSource random)
        { if (direction == Direction.DOWN && !state.canSurvive(level, pos)) ticks.scheduleTick(pos, this, 1); return state; }
        @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        { if (!state.canSurvive(level, pos)) level.destroyBlock(pos, true); }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
        { return take(level, pos, player); }
        @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
        { return player.isShiftKeyDown() ? InteractionResult.PASS : take(level, pos, player); }
        private InteractionResult take(Level level, BlockPos pos, Player player)
        {
            if (player.isShiftKeyDown()) return InteractionResult.PASS;
            if (!(level instanceof ServerLevel)) return InteractionResult.SUCCESS;
            while (level.getBlockState(pos.above()).getBlock() == this) pos = pos.above();
            if (!(level.getBlockEntity(pos) instanceof Data data) || !data.ready()) return InteractionResult.FAIL;
            BlockState state = level.getBlockState(pos); ItemStack entry = data.entries.removeLast();
            if (!player.isCreative() && !player.getInventory().add(entry)) Block.popResource(level, pos, entry);
            if (data.entries.isEmpty()) { data.discard = true; level.removeBlock(pos, false); }
            else { level.setBlock(pos, state.setValue(count(), state.getValue(count()) - 1), Block.UPDATE_ALL); data.changed(); }
            return InteractionResult.SUCCESS;
        }
    }
    static final class Single extends Pile
    { Single(Properties p) { super(p); } @Override IntegerProperty count() { return COUNT; } @Override int layerSize() { return 8; } }
    static final class Double extends Pile
    { Double(Properties p) { super(p); } @Override IntegerProperty count() { return DOUBLE_COUNT; } @Override int layerSize() { return 6; } }

    static final class Data extends BlockEntity
    {
        final List<ItemStack> entries = new ArrayList<>();
        Tag unresolved; boolean discard;
        Data(BlockPos pos, BlockState state) { super(TYPE, pos, state); }
        boolean ready()
        {
            return unresolved == null && getBlockState().getBlock() instanceof Pile pile
                && entries.size() == getBlockState().getValue(pile.count()) && entries.stream().allMatch(stack -> !stack.isEmpty() && stack.getCount() == 1);
        }
        void changed()
        {
            setChanged();
            if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
        @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) { return saveCustomOnly(registries); }
        @Override protected void loadAdditional(ValueInput input)
        {
            super.loadAdditional(input); entries.clear(); unresolved = null;
            var raw = input.read("stacks", PotteryLegacyComponents.RAW_TAG);
            if (raw.isPresent())
            {
                var decoded = ItemStack.CODEC.listOf().parse(input.lookup().createSerializationContext(NbtOps.INSTANCE), raw.get()).result();
                if (decoded.isPresent()) entries.addAll(decoded.get());
                else unresolved = raw.get().copy();
            }
        }
        @Override protected void saveAdditional(ValueOutput output)
        {
            super.saveAdditional(output);
            if (unresolved != null) output.store("stacks", PotteryLegacyComponents.RAW_TAG, unresolved);
            else output.store("stacks", ItemStack.CODEC.listOf(), entries);
        }
        @Override public void preRemoveSideEffects(BlockPos pos, BlockState state)
        {
            super.preRemoveSideEffects(pos, state);
            if (!(level instanceof ServerLevel server) || discard) return;
            if (!ready())
            {
                ItemStack recovery = new ItemStack(state.getBlock() instanceof Double ? doubleRecovery : singleRecovery);
                recovery.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(TYPE, saveCustomOnly(server.registryAccess())));
                Pile pile = (Pile) state.getBlock();
                recovery.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(pile.count(), state));
                Block.popResource(server, pos, recovery);
            }
            else for (ItemStack stack : entries) Block.popResource(server, pos, stack.copy());
            entries.clear(); unresolved = null;
        }
    }
    private IngotPiles() {}
}

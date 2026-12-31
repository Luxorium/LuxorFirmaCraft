/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import net.dries007.tfc.fabric.util.data.Fuel;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

final class Firepit extends BaseEntityBlock
{
    static final IntegerProperty LOGS = IntegerProperty.create("logs", 0, 4);
    static final TagKey<Item> STICKS = TagKey.create(Registries.ITEM, LFC.id("firepit_sticks"));
    static final TagKey<Item> KINDLING = TagKey.create(Registries.ITEM, LFC.id("firepit_kindling"));
    static final TagKey<Item> INITIAL = TagKey.create(Registries.ITEM, LFC.id("firepit_logs"));
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 5, 16);
    static BlockEntityType<FirepitData> type;

    static void register()
    {
        for (String path : List.of("powder/wood_ash", "stick_bundle", "stick_bunch")) LFC.item(path, Item::new);
        final Block pit = LFC.block("firepit", Firepit::new);
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("firepit"),
            FabricBlockEntityTypeBuilder.create(FirepitData::new, pit).build());
        FirepitMenu.register();
        Bellows.register();
        Pottery.registerFirepit(Firepit::light);
    }

    Firepit(Properties p)
    {
        super(p.strength(0.4f).noOcclusion().sound(BlockSoundSets.STONE).pushReaction(PushReaction.IMMOVEABLE)
            .lightLevel(state -> state.getValue(LIT) ? 15 : 0));
        registerDefaultState(defaultBlockState().setValue(LIT, false).setValue(HORIZONTAL_AXIS, Direction.Axis.X).setValue(LOGS, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(LIT, HORIZONTAL_AXIS, LOGS); }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        return defaultBlockState().setValue(HORIZONTAL_AXIS, context.getHorizontalDirection().getAxis());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new FirepitData(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual)
    {
        return level.isClientSide() ? null : createTickerHelper(actual, type, FirepitData::tick);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        final BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
        Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        return direction == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (stack.is(LFC.item("firestarter"))) return InteractionResult.PASS;
        if (stack.is(Items.FLINT_AND_STEEL))
        {
            if (level instanceof ServerLevel server && server.mayInteract(player, pos) && server.getBlockEntity(pos) instanceof FirepitData pit && pit.light(server))
                stack.hurtAndBreak(1, player, hand);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof FirepitData pit)
            FirepitMenu.open(server, pit);
        return InteractionResult.SUCCESS;
    }

    // Port of StartFireEvent's dropped-item recipe. Only take the fuel that fits.
    private static boolean light(ServerLevel level, BlockPos pos, Player player)
    {
        if (level.getBlockEntity(pos) instanceof FirepitData pit)
        {
            if (level.getRandom().nextFloat() < 0.5f) pit.light(level);
            return true;
        }
        if (!level.isEmptyBlock(pos)) return false;
        final BlockState state = LFC.block("firepit").defaultBlockState().setValue(HORIZONTAL_AXIS, player.getDirection().getAxis());
        if (!state.canSurvive(level, pos)) return false;
        final List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(0.5, 0, 0.5), ItemEntity::isAlive);
        final List<ItemEntity> sticks = new ArrayList<>(), kindling = new ArrayList<>(), logs = new ArrayList<>();
        int count = 0, extra = 0;
        for (ItemEntity entity : items)
        {
            final ItemStack stack = entity.getItem();
            if (stack.is(STICKS)) { sticks.add(entity); count += stack.getCount(); }
            else if (stack.is(KINDLING)) { kindling.add(entity); extra += stack.getCount(); }
            else if (stack.is(INITIAL) && Fuel.get(stack) != null) logs.add(entity);
        }
        if (count < 3 || logs.isEmpty()) return false;
        final float chance = (level.isRainingAt(pos) ? 0.15f : 0.5f) + Math.min(0.5f, extra * 0.1f);
        if (level.getRandom().nextFloat() >= chance) return true;
        if (!level.setBlock(pos, state, UPDATE_ALL) || !(level.getBlockEntity(pos) instanceof FirepitData pit)) return true;
        for (ItemEntity entity : logs) pit.feed(entity);
        if (pit.light(level))
        {
            consume(sticks, 3);
            consume(kindling, 5);
        }
        return true;
    }

    static void consume(List<ItemEntity> drops, int count)
    {
        for (ItemEntity drop : drops)
        {
            if (count <= 0) break;
            final ItemStack remaining = drop.getItem().copy();
            final int taken = Math.min(count, remaining.getCount());
            remaining.shrink(taken);
            count -= taken;
            if (remaining.isEmpty()) drop.discard();
            else drop.setItem(remaining);
        }
    }

    static void igniteSound(Level level, BlockPos pos)
    {
        level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1, 1);
    }
}

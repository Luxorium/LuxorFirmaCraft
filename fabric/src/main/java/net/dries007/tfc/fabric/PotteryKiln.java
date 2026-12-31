/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayDeque;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class PotteryKiln extends Block implements EntityBlock
{
    private static final TagKey<Item> LOGS = TagKey.create(Registries.ITEM, LFC.id("pit_kiln_logs"));
    private static final int READY = 15, LIT = 16, PLACED = 17, BURN_TIME = 7200;
    private static final IntegerProperty STAGE = IntegerProperty.create("stage", 0, 20);
    private static final VoxelShape[] SHAPES = shapes();
    private static BlockEntityType<KilnData> type;

    private static Predicate<ItemStack> canCast = stack -> false;
    private static FiringAction casting;

    @FunctionalInterface
    interface FiringAction
    {
        ItemStack fire(ItemStack stack, int temperature, Level level);
    }

    static void registerCasting(Predicate<ItemStack> accepts, FiringAction action)
    {
        canCast = accepts;
        casting = action;
    }

    private static boolean canFire(ItemStack stack)
    {
        return !stack.isEmpty() && (Pottery.firing(stack) != null || canCast.test(stack));
    }

    static void register()
    {
        final ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, LFC.id("pit_kiln"));
        final PotteryKiln kiln = Registry.register(BuiltInRegistries.BLOCK, key, new PotteryKiln(Properties.of().setId(key)));
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("pit_kiln"), FabricBlockEntityTypeBuilder.create(KilnData::new, kiln).build());
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !player.mayBuild() || hit.getDirection() != Direction.UP)
                return InteractionResult.PASS;
            final ItemStack stack = player.getItemInHand(hand);
            final BlockPos pos = hit.getBlockPos().above();
            if (!canFire(stack) || !level.isEmptyBlock(pos) || !level.mayInteract(player, pos) || !valid(level, pos))
                return InteractionResult.PASS;
            if (level instanceof ServerLevel && level.setBlock(pos, kiln.defaultBlockState(), UPDATE_ALL)
                && level.getBlockEntity(pos) instanceof KilnData data)
            {
                data.add(stack, 0, player);
                data.describe(player, PLACED);
            }
            return InteractionResult.SUCCESS;
        });
    }

    private PotteryKiln(Properties properties)
    {
        super(properties.strength(0.4f).noOcclusion().noLootTable().sound(BlockSoundSets.GRASS)
            .pushReaction(PushReaction.IMMOVEABLE).lightLevel(s -> s.getValue(STAGE) == LIT ? 15 : 0));
        registerDefaultState(defaultBlockState().setValue(STAGE, PLACED));
    }

    private static VoxelShape[] shapes()
    {
        final VoxelShape[] result = new VoxelShape[21];
        for (int i = 0; i < 8; i++)
        {
            result[i] = box(0, 0, 0, 16, i + 1, 16);
        }
        for (int i = 0; i < 8; i++)
        {
            int x = (i % 4) * 4, y = i < 4 ? 8 : 12;
            result[i + 8] = Shapes.or(result[i + 7], box(x, y, 0, x + 4, y + 4, 16));
        }
        result[LIT] = Shapes.block();
        for (int i = PLACED; i <= 20; i++) result[i] = box(0, 0, 0, 16, 3, 16);
        return result;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(STAGE);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state)
    {
        return new KilnData(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        return SHAPES[state.getValue(STAGE)];
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction facing, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        if (facing == Direction.DOWN && !neighbor.isFaceSturdy(level, neighborPos, Direction.UP)) return Blocks.AIR.defaultBlockState();
        if (facing == Direction.UP && neighbor.is(Blocks.FIRE) && state.getValue(STAGE) == READY) ticks.scheduleTick(pos, this, 1);
        return state;
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos)
    {
        return state.getValue(STAGE) == LIT ? 0 : super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random)
    {
        if (state.getValue(STAGE) == LIT)
            level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, pos.getX() + random.nextFloat(), pos.getY() + 1, pos.getZ() + random.nextFloat(), 0, 0.12, 0);
    }

    private static boolean valid(Level level, BlockPos pos)
    {
        if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) return false;
        for (Direction direction : Direction.Plane.HORIZONTAL)
        {
            final BlockPos side = pos.relative(direction);
            final BlockState wall = level.getBlockState(side);
            final var fuel = FlammableBlockRegistry.getDefaultInstance().get(wall.getBlock());
            if (!wall.isFaceSturdy(level, side, direction.getOpposite()) || wall.ignitedByLava() || (fuel != null && fuel.getBurnOdds() > 0))
                return false;
        }
        return true;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (hand != InteractionHand.MAIN_HAND || !player.mayBuild()) return InteractionResult.PASS;
        final int stage = state.getValue(STAGE);
        // Stop placement above a full kiln on both the client and the server.
        if ((stage == READY || stage == LIT) && stack.is(LOGS)) return InteractionResult.CONSUME;
        if (stage == READY && (stack.is(LFC.item("firestarter")) || stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE)))
            return InteractionResult.PASS;
        if (stack.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof KilnData data)
        {
            final int current = stage >= PLACED ? -1 : stage;
            final int straw = strawValue(stack);
            final int next;
            if (stage >= PLACED && stage < 20 && canFire(stack) && !large(stack) && !large(data.stacks.getFirst()))
            {
                data.add(stack, stage - PLACED + 1, player);
                next = stage + 1;
            }
            else if (straw > 0 && current + straw <= 7)
            {
                next = current + straw;
                data.add(stack, 4 + next, player);
            }
            else if (current >= 7 && current < READY && stack.is(LOGS))
            {
                next = current + 1;
                data.add(stack, 4 + next, player);
            }
            else
            {
                data.describe(player, stage);
                return InteractionResult.SUCCESS;
            }
            level.setBlock(pos, state.setValue(STAGE, next), UPDATE_ALL);
            if (next == READY) level.scheduleTick(pos, this, 10);
            final BlockState sound = next < 8 ? Blocks.HAY_BLOCK.defaultBlockState() : next <= READY ? Blocks.OAK_LOG.defaultBlockState() : Blocks.CLAY.defaultBlockState();
            sound.getSounds(level).placeSound().ifPresent(s -> level.playSound(null, pos, s.value(), SoundSource.BLOCKS, 1, 1));
            data.describe(player, next);
        }
        return InteractionResult.SUCCESS;
    }

    static boolean large(ItemStack stack)
    {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().contains("large_vessel") || stack.is(LFC.item("ceramic/unfired_pot")) || stack.is(LFC.item("ceramic/pot"));
    }

    private static int strawValue(ItemStack stack)
    {
        return stack.is(LFC.item("straw")) ? 1 : stack.is(LFC.item("thatch")) ? 4 : 0;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        if (!player.mayBuild()) return InteractionResult.PASS;
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof KilnData data)
        {
            final int stage = state.getValue(STAGE);
            if (stage == LIT)
            {
                data.describe(player, stage);
                return InteractionResult.SUCCESS;
            }
            final int slot = stage >= PLACED ? stage - PLACED : 4 + stage;
            final ItemStack taken = data.stacks.set(slot, ItemStack.EMPTY);
            final int next = stage - Math.max(1, strawValue(taken));
            data.setChanged();
            player.getInventory().placeItemBackInInventory(taken, Prediction.SERVER_ONLY);
            if (stage >= PLACED || next < 0) data.uncover(level, pos);
            else level.setBlock(pos, state.setValue(STAGE, next), UPDATE_ALL);
        }
        return InteractionResult.SUCCESS;
    }

    static void light(ServerLevel level, BlockPos origin)
    {
        final ArrayDeque<BlockPos> pending = new ArrayDeque<>();
        pending.add(origin);
        while (!pending.isEmpty())
        {
            final BlockPos pos = pending.removeFirst();
            if (!(level.getBlockEntity(pos) instanceof KilnData data) || data.getBlockState().getValue(STAGE) != READY
                || !valid(level, pos) || (!level.isEmptyBlock(pos.above()) && !level.getBlockState(pos.above()).is(Blocks.FIRE))) continue;
            if (!data.loaded()) continue;
            data.litAt = CalendarSystem.playerTicks(level);
            data.reachedPeak = false;
            data.stacks.subList(4, 20).replaceAll(ignored -> ItemStack.EMPTY);
            data.setChanged();
            level.setBlock(pos, data.getBlockState().setValue(STAGE, LIT), UPDATE_ALL);
            level.setBlock(pos.above(), Blocks.FIRE.defaultBlockState(), UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1, 1);
            level.scheduleTick(pos, data.getBlockState().getBlock(), 1);
            for (int x = -1; x <= 1; x += 2)
                for (int z = -1; z <= 1; z += 2)
                    pending.add(pos.offset(x, 0, z));
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (!(level.getBlockEntity(pos) instanceof KilnData data)) return;
        final int stage = state.getValue(STAGE);
        final BlockPos above = pos.above();
        if (stage == READY)
        {
            if (level.getBlockState(above).is(Blocks.FIRE) || !level.getEntitiesOfClass(ItemEntity.class, new AABB(above),
                e -> e.getItem().is(Items.TORCH) && e.tickCount >= 40).isEmpty()) light(level, pos);
            if (level.getBlockState(pos).equals(state)) level.scheduleTick(pos, this, 10);
        }
        else if (stage == LIT)
        {
            final long elapsed = CalendarSystem.playerTicks(level) - data.litAt;
            final boolean burning = valid(level, pos) && (level.isEmptyBlock(above) || level.getBlockState(above).is(Blocks.FIRE));
            if (burning)
            {
                data.fire(Math.min(1400f, 1400f * elapsed * 1.125f / BURN_TIME), random);
                if (elapsed < BURN_TIME)
                {
                    if (level.isEmptyBlock(above)) level.setBlock(above, Blocks.FIRE.defaultBlockState(), UPDATE_ALL);
                    level.scheduleTick(pos, this, 1);
                    return;
                }
            }
            if (burning) data.finishCasting(level);
            if (level.getBlockState(above).is(Blocks.FIRE)) level.removeBlock(above, false);
            level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1, 1);
            data.uncover(level, pos);
        }
    }

    static final class KilnData extends BlockEntity
    {
        // Slots 0–3 hold pottery. Fuel is stored at 4 + stage, including the final layer for each thatch.
        private final NonNullList<ItemStack> stacks = NonNullList.withSize(20, ItemStack.EMPTY);
        private long litAt;
        private boolean reachedPeak;

        KilnData(BlockPos pos, BlockState state)
        {
            super(type, pos, state);
        }

        ItemStack displayed(int slot)
        {
            final int stage = getBlockState().getValue(STAGE);
            return stage > 9 && stage < PLACED ? ItemStack.EMPTY : stacks.get(slot);
        }

        @Override
        public ClientboundBlockEntityDataPacket getUpdatePacket()
        {
            return ClientboundBlockEntityDataPacket.create(this);
        }

        @Override
        public CompoundTag getUpdateTag(HolderGetter.Provider registries)
        {
            return saveCustomOnly(registries);
        }

        void add(ItemStack stack, int slot, Player player)
        {
            stacks.set(slot, stack.copyWithCount(1));
            stack.consume(1, player);
            setChanged();
        }

        boolean loaded()
        {
            if (stacks.getFirst().isEmpty()) return false;
            int straw = 0;
            for (int i = 4; i < 12; i++) straw += strawValue(stacks.get(i));
            for (int i = 12; i < 20; i++) if (!stacks.get(i).is(LOGS)) return false;
            return straw == 8;
        }

        void describe(Player player, int stage)
        {
            if (stage == LIT && level instanceof ServerLevel server)
                player.sendOverlayMessage(Component.literal("Pit kiln · " + Math.max(0, (litAt + BURN_TIME - CalendarSystem.playerTicks(server) + 19) / 20) + " s"));
            else if (stage == READY)
                player.sendOverlayMessage(Component.literal("Pit kiln · Ready to light"));
            else if (stage >= PLACED)
                player.sendOverlayMessage(Component.literal("Pit kiln · " + (stage - PLACED + 1) + " / 4 · ").append(stacks.get(stage - PLACED).getHoverName()));
            else
                player.sendOverlayMessage(Component.literal("Pit kiln · " + Math.min(8, stage + 1) + " / 8 straw · " + Math.max(0, stage - 7) + " / 8 logs"));
        }

        void fire(float temperature, RandomSource random)
        {
            if (reachedPeak) return;
            reachedPeak = temperature >= 1400;
            if (reachedPeak) setChanged();
            for (int i = 0; i < 4; i++)
            {
                final ItemStack stack = stacks.get(i);
                if (stack.isEmpty()) continue;
                final Pottery.Firing recipe = Pottery.firing(stack);
                if (recipe == null || temperature < recipe.temperature()) continue;
                final ItemStack output = random.nextFloat() < recipe.chance()
                    ? new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(recipe.output())).orElseThrow()) : ItemStack.EMPTY;
                stacks.set(i, output);
                setChanged();
            }
        }

        void finishCasting(ServerLevel level)
        {
            // Molten metal starts cooling when the kiln burns out, not when it first reaches peak heat.
            for (int i = 0; i < 4; i++)
            {
                final ItemStack stack = stacks.get(i);
                if (!stack.isEmpty() && canCast.test(stack)) stacks.set(i, casting.fire(stack, 1400, level));
            }
        }

        void uncover(Level level, BlockPos pos)
        {
            int count = 0;
            for (int i = 0; i < 4; i++)
            {
                if (!stacks.get(i).isEmpty())
                {
                    if (count != i) stacks.set(count, stacks.set(i, ItemStack.EMPTY));
                    count++;
                }
            }
            if (count == 0) level.removeBlock(pos, false);
            else level.setBlock(pos, getBlockState().setValue(STAGE, PLACED + count - 1), UPDATE_ALL);
            setChanged();
        }

        @Override
        public void preRemoveSideEffects(BlockPos pos, BlockState state)
        {
            super.preRemoveSideEffects(pos, state);
            if (level instanceof ServerLevel)
                for (ItemStack stack : stacks) if (!stack.isEmpty()) popResource(level, pos, stack.copyAndClear());
        }

        @Override
        protected void saveAdditional(ValueOutput out)
        {
            super.saveAdditional(out);
            ContainerHelper.saveAllItems(out, stacks);
            out.putLong("litAt", litAt);
            out.putBoolean("reachedPeak", reachedPeak);
        }

        @Override
        protected void loadAdditional(ValueInput in)
        {
            super.loadAdditional(in);
            stacks.clear();
            ContainerHelper.loadAllItems(in, stacks);
            litAt = in.getLongOr("litAt", 0);
            reachedPeak = in.getBooleanOr("reachedPeak", false);
        }
    }
}

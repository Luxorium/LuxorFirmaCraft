/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.ArrayDeque;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.item.component.BlockItemStateProperties;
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
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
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
    private static final TagKey<Item> STRAW = TagKey.create(Registries.ITEM, LFC.id("pit_kiln_straw"));
    private static final TagKey<Item> FOUR_STRAW = TagKey.create(Registries.ITEM, LFC.id("pit_kiln_4_straw"));
    private static final int READY = 15, LIT = 16, PLACED = 17;
    static int burnTimeTicks() { return KilnConfig.get().ticks(); }
    static float maxTemperature() { return KilnConfig.get().temperature(); }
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

    private static boolean canFire(Level level, ItemStack stack)
    {
        if (stack.isEmpty()) return false;
        if (Pottery.firing(stack) != null || canCast.test(stack) || Metals.heat(stack) != null || stack.has(HeatComponent.TYPE)) return true;
        return level instanceof ServerLevel server && server.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE,
            new FirepitHeatingRecipe.Input(stack), server).isPresent();
    }

    static void register()
    {
        KilnConfig.register();
        final ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, LFC.id("pit_kiln"));
        final PotteryKiln kiln = Registry.register(BuiltInRegistries.BLOCK, key, new PotteryKiln(Properties.of().setId(key)));
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("pit_kiln"), FabricBlockEntityTypeBuilder.create(KilnData::new, kiln).build());
        LFC.item("pit_kiln", p -> new BlockItem(kiln, p.useBlockDescriptionPrefix()));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !player.mayBuild() || hit.getDirection() != Direction.UP)
                return InteractionResult.PASS;
            final ItemStack stack = player.getItemInHand(hand);
            final BlockPos pos = hit.getBlockPos().above();
            if (!canFire(level, stack) || !level.isEmptyBlock(pos) || !level.mayInteract(player, pos) || !valid(level, pos))
                return InteractionResult.PASS;
            if (level instanceof ServerLevel && level.setBlock(pos, kiln.defaultBlockState().setValue(STAGE, PLACED), UPDATE_ALL)
                && level.getBlockEntity(pos) instanceof KilnData data)
            {
                data.add(stack, 0, player);
                data.describe(player, PLACED);
            }
            return InteractionResult.SUCCESS;
        });
    }

    static boolean convertPlaced(ServerLevel level, BlockPos pos, PotteryPlacedItem.Data placed, ItemStack straw, Player player)
    {
        final int value = strawValue(straw);
        if (value <= 0 || placed.items.stream().allMatch(ItemStack::isEmpty) || !valid(level, pos)) return false;
        final Block kiln = BuiltInRegistries.BLOCK.getOptional(LFC.id("pit_kiln")).orElse(null);
        if (!(kiln instanceof PotteryKiln)) return false;
        final NonNullList<ItemStack> saved = NonNullList.withSize(4, ItemStack.EMPTY);
        for (int i = 0; i < 4; i++) saved.set(i, placed.items.get(i).copy());
        placed.transferring = true;
        if (!level.setBlock(pos, kiln.defaultBlockState().setValue(STAGE, value - 1), UPDATE_ALL))
        { placed.transferring = false; return false; }
        if (!(level.getBlockEntity(pos) instanceof KilnData data))
        {
            for (ItemStack stack : saved) if (!stack.isEmpty()) Block.popResource(level, pos, stack);
            return true;
        }
        for (int i = 0; i < 4; i++) { data.stacks.set(i, saved.get(i)); data.rotations[i] = placed.rotations[i]; }
        data.holdingLarge = placed.large;
        data.add(straw, 4 + value - 1, player);
        data.describe(player, value - 1);
        return true;
    }

    private PotteryKiln(Properties properties)
    {
        super(properties.strength(0.6f).noOcclusion().noLootTable().sound(BlockSoundSets.WOOD)
            .lightLevel(s -> s.getValue(STAGE) == LIT ? 15 : 0));
        registerDefaultState(defaultBlockState().setValue(STAGE, 0));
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
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual)
    {
        if (level.isClientSide() || actual != type) return null;
        return (world, pos, current, entity) -> {
            if (entity instanceof KilnData kiln && kiln.needsTick)
            {
                kiln.needsTick = false;
                if (current.getValue(STAGE) == READY || current.getValue(STAGE) == LIT)
                    world.scheduleTick(pos, this, 1);
            }
        };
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
        return state.getValue(STAGE) == LIT && !(level.getBlockEntity(pos) instanceof KilnData data && data.unresolved != null)
            ? 0 : super.getDestroyProgress(state, player, level, pos);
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
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof KilnData kiln && kiln.unresolved != null)
        { player.sendOverlayMessage(Component.translatable("tfc.fabric.recovery", state.getBlock().getName())); return InteractionResult.CONSUME; }
        final int stage = state.getValue(STAGE);
        // Stop placement above a full kiln on both the client and the server.
        if ((stage == READY || stage == LIT) && stack.is(LOGS)) return InteractionResult.CONSUME;
        if (stage == READY && (stack.is(LFC.item("firestarter")) || stack.is(LFC.item("flint_and_pyrite")) || stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE)))
            return InteractionResult.PASS;
        if (stack.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof KilnData data)
        {
            final int current = stage >= PLACED ? -1 : stage;
            final int straw = strawValue(stack);
            final int next;
            if (stage >= PLACED && stage < 20 && canFire(level, stack) && !large(stack) && !large(data.stacks.getFirst()))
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
        return !stack.isEmpty() && !net.dries007.tfc.fabric.common.component.size.ItemSizeManager.get(stack).getSize(stack)
            .isEqualOrSmallerThan(TFCConfig.SERVER.maxPlacedItemSize.get());
    }

    private static int strawValue(ItemStack stack)
    {
        return stack.is(FOUR_STRAW) ? 4 : stack.is(STRAW) ? 1 : 0;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        if (!player.mayBuild()) return InteractionResult.PASS;
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof KilnData data && data.unresolved != null)
        { player.sendOverlayMessage(Component.translatable("tfc.fabric.recovery", state.getBlock().getName())); return InteractionResult.CONSUME; }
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

    static boolean light(ServerLevel level, BlockPos origin)
    {
        boolean litOrigin = false;
        final ArrayDeque<BlockPos> pending = new ArrayDeque<>();
        pending.add(origin);
        while (!pending.isEmpty())
        {
            final BlockPos pos = pending.removeFirst();
            if (!(level.getBlockEntity(pos) instanceof KilnData data) || data.getBlockState().getValue(STAGE) != READY
                || !valid(level, pos) || (!level.isEmptyBlock(pos.above()) && !level.getBlockState(pos.above()).is(Blocks.FIRE))) continue;
            if (data.unresolved != null || !data.loaded()) continue;
            if (pos.equals(origin)) litOrigin = true;
            data.litAt = CalendarSystem.playerTicks(level);
            data.reachedPeak = false;
            data.setChanged();
            level.setBlock(pos, data.getBlockState().setValue(STAGE, LIT), UPDATE_ALL);
            level.setBlock(pos.above(), Blocks.FIRE.defaultBlockState(), UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1, 1);
            level.scheduleTick(pos, data.getBlockState().getBlock(), 1);
            for (int x = -1; x <= 1; x += 2)
                for (int z = -1; z <= 1; z += 2)
                    pending.add(pos.offset(x, 0, z));
        }
        return litOrigin;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (!(level.getBlockEntity(pos) instanceof KilnData data) || data.unresolved != null) return;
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
                data.fire(level, maxTemperature() * Math.clamp(elapsed * 1.125f / burnTimeTicks(), 0f, 1f), random);
                if (elapsed < burnTimeTicks())
                {
                    if (level.isEmptyBlock(above)) level.setBlock(above, Blocks.FIRE.defaultBlockState(), UPDATE_ALL);
                    level.scheduleTick(pos, this, 1);
                    return;
                }
            }
            data.stacks.subList(4, 20).replaceAll(ignored -> ItemStack.EMPTY);
            if (level.getBlockState(above).is(Blocks.FIRE)) level.removeBlock(above, false);
            level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1, 1);
            data.uncover(level, pos);
        }
    }

    static final class KilnData extends BlockEntity
    {
        // Slots 0–3 hold pottery. Fuel is stored at 4 + stage, including the final layer for each thatch.
        private final NonNullList<ItemStack> stacks = NonNullList.withSize(20, ItemStack.EMPTY);
        final float[] rotations = new float[4];
        private boolean holdingLarge, transferring;
        private long litAt;
        private boolean reachedPeak;
        private boolean needsTick = true;
        private CompoundTag unresolved;

        KilnData(BlockPos pos, BlockState state)
        {
            super(type, pos, state);
        }

        boolean holdingLarge() { return holdingLarge; }

        boolean inspectionLit() { return getBlockState().getValue(STAGE) == LIT; }
        boolean inspectionReady() { return unresolved == null; }
        long inspectionRemaining(ServerLevel server) { return litAt + burnTimeTicks() - CalendarSystem.playerTicks(server); }
        int inspectionStraw() { int total = 0; for (int i = 4; i < 12; i++) total += strawValue(stacks.get(i)); return total; }
        int inspectionLogs() { int total = 0; for (int i = 12; i < 20; i++) if (!stacks.get(i).isEmpty()) total++; return total; }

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
            if (slot < rotations.length)
            {
                rotations[slot] = Math.round(player.getYRot() / 15f) * 15f;
                if (slot == 0) holdingLarge = large(stack);
            }
            stack.consume(1, player);
            syncContents();
        }

        private void syncContents()
        {
            setChanged();
            if (level instanceof ServerLevel && level.getBlockEntity(worldPosition) == this)
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), UPDATE_ALL);
        }

        boolean loaded()
        {
            if (stacks.subList(0,4).stream().allMatch(ItemStack::isEmpty)) return false;
            int straw = 0;
            for (int i = 4; i < 12; i++) straw += strawValue(stacks.get(i));
            for (int i = 12; i < 20; i++) if (!stacks.get(i).is(LOGS)) return false;
            return straw == 8;
        }

        void describe(Player player, int stage)
        {
            final Component name = getBlockState().getBlock().getName();
            if (stage == LIT && level instanceof ServerLevel server)
                player.sendOverlayMessage(Component.translatable("tfc.fabric.kiln.time", name,
                    Math.max(0, (litAt + burnTimeTicks() - CalendarSystem.playerTicks(server) + 19) / 20)));
            else if (stage == READY)
                player.sendOverlayMessage(Component.translatable("tfc.fabric.kiln.ready", name));
            else if (stage >= PLACED)
                player.sendOverlayMessage(Component.translatable("tfc.fabric.kiln.item", name, stage - PLACED + 1, stacks.get(stage - PLACED).getHoverName()));
            else
                player.sendOverlayMessage(Component.translatable("tfc.fabric.kiln.fuel", name, Math.min(8, stage + 1), Math.max(0, stage - 7)));
        }

        void fire(ServerLevel level, float temperature, RandomSource random)
        {
            if (!reachedPeak && temperature >= maxTemperature()) { reachedPeak = true; setChanged(); }
            for (int i = 0; i < 4; i++)
            {
                final ItemStack stack = stacks.get(i);
                if (stack.isEmpty()) continue;
                HeatComponent.setTemperature(stack, level, temperature);
                if (stack.has(HeatComponent.TYPE)) setChanged();
                if (canCast.test(stack))
                {
                    final ItemStack heated = casting.fire(stack, (int) temperature, level);
                    if (heated != stack) { stacks.set(i, heated); setChanged(); }
                    continue;
                }
                final FirepitHeatingRecipe.Input input = new FirepitHeatingRecipe.Input(stack);
                final FirepitHeatingRecipe recipe = level.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE, input, level)
                    .map(holder -> holder.value()).orElse(null);
                if (recipe == null || temperature < recipe.temperature()) continue;
                ItemStack output = recipe.assemble(input);
                // Upstream pit kilns discard fluid outputs. Preserve an input only
                // if a declared item output is missing from the local registry.
                if (!recipe.output().item().isEmpty() && output.isEmpty()) continue;
                if (recipe.output().chance() < 1 && random.nextFloat() >= recipe.output().chance()) output = ItemStack.EMPTY;
                else
                {
                    if (recipe.output().copyFood()) output = Survival.copyAge(level, stack, output);
                    HeatComponent.setTemperature(output, level, temperature);
                }
                stacks.set(i, output);
                setChanged();
            }
        }

        void uncover(Level level, BlockPos pos)
        {
            final NonNullList<ItemStack> saved=NonNullList.withSize(4,ItemStack.EMPTY);
            boolean any=false;
            for(int i=0;i<4;i++) { saved.set(i,stacks.get(i).copy()); any |= !saved.get(i).isEmpty(); }
            if(!any) { level.removeBlock(pos,false); return; }
            transferring=true;
            if(!level.setBlock(pos,LFC.block("placed_item").defaultBlockState(),UPDATE_ALL)) { transferring=false; return; }
            if(level.getBlockEntity(pos) instanceof PotteryPlacedItem.Data placed)
            {
                for(int i=0;i<4;i++) { placed.items.set(i,saved.get(i)); placed.rotations[i]=rotations[i]; }
                placed.large=holdingLarge; placed.changed();
            }
            else for(ItemStack stack:saved) if(!stack.isEmpty()) Block.popResource(level,pos,stack);
        }

        @Override
        public void preRemoveSideEffects(BlockPos pos, BlockState state)
        {
            super.preRemoveSideEffects(pos, state);
            if (!(level instanceof ServerLevel) || transferring) return;
            if (unresolved != null)
            {
                ItemStack recovery = new ItemStack(LFC.item("pit_kiln"));
                CompoundTag data = new CompoundTag(); data.put("tfcUnresolved", unresolved.copy());
                recovery.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(type, data));
                recovery.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(STAGE, state));
                popResource(level, pos, recovery);
            }
            else for (int i=0;i<stacks.size();i++)
                if ((i<4 || state.getValue(STAGE)!=LIT) && !stacks.get(i).isEmpty()) popResource(level, pos, stacks.get(i).copyAndClear());
        }

        @Override
        protected void saveAdditional(ValueOutput out)
        {
            super.saveAdditional(out);
            if (unresolved != null) out.store("tfcUnresolved", CompoundTag.CODEC, unresolved);
            else ContainerHelper.saveAllItems(out, stacks);
            out.putLong("litAt", litAt);
            out.putBoolean("reachedPeak", reachedPeak);
            out.putBoolean("isHoldingLargeItem", holdingLarge);
            for (int i = 0; i < rotations.length; i++) out.putFloat("rotation" + (i + 1), rotations[i]);
        }

        @Override
        protected void loadAdditional(ValueInput in)
        {
            super.loadAdditional(in);
            stacks.clear();
            for (int i = 0; i < rotations.length; i++) rotations[i] = in.getFloatOr("rotation" + (i + 1), 0f);
            final ValueInput source = in.child("tfcUnresolved").orElse(in);
            final boolean legacy = source.child("inventory").isPresent() && !source.getBooleanOr("native", false);
            unresolved = null;
            if (legacy)
            {
                final NonNullList<ItemStack> contents = NonNullList.withSize(4, ItemStack.EMPTY);
                final NonNullList<ItemStack> straw = NonNullList.withSize(8, ItemStack.EMPTY);
                final NonNullList<ItemStack> logs = NonNullList.withSize(8, ItemStack.EMPTY);
                final CompoundTag badContents = PotterySavedInventory.load(source, "inventory", contents);
                final CompoundTag badStraw = source.child("strawItems").isPresent() ? PotterySavedInventory.load(source, "strawItems", straw) : null;
                final CompoundTag badLogs = source.child("logItems").isPresent() ? PotterySavedInventory.load(source, "logItems", logs) : null;
                litAt = source.getLongOr("litTick", 0);
                if (badContents != null || badStraw != null || badLogs != null)
                {
                    unresolved = new CompoundTag();
                    for (String key : java.util.List.of("inventory", "strawItems", "logItems"))
                        source.read(key, CompoundTag.CODEC).ifPresent(tag -> unresolved.put(key, tag));
                    unresolved.putLong("litTick", litAt);
                    unresolved.putBoolean("isLit", source.getBooleanOr("isLit", false));
                }
                else
                {
                    for (int i = 0; i < 4; i++) stacks.set(i, contents.get(i));
                    for (int i = 0; i < 8; i++) { stacks.set(4 + i, straw.get(i)); stacks.set(12 + i, logs.get(i)); }
                }
                reachedPeak = false;
            }
            else
            {
                final CompoundTag bad = PotterySavedInventory.load(source, "nativeInventory", stacks);
                litAt = source.getLongOr("litAt", 0);
                reachedPeak = source.getBooleanOr("reachedPeak", false);
                if (bad != null)
                {
                    unresolved = new CompoundTag(); unresolved.putBoolean("native", true); unresolved.put("nativeInventory", bad);
                    unresolved.putLong("litAt", litAt); unresolved.putBoolean("reachedPeak", reachedPeak);
                }
            }
            holdingLarge = in.getBooleanOr("isHoldingLargeItem", large(stacks.getFirst()));
            needsTick = true;
        }
    }
}

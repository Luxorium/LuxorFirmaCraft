/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

public final class Torches
{
    static final long BURN_TICKS = 86400;
    private static final TagKey<Item> CAN_BE_LIT = TagKey.create(Registries.ITEM, LFC.id("can_be_lit_on_torch"));
    private static final TagKey<Block> DROPPED_IGNITES = TagKey.create(Registries.BLOCK, LFC.id("lit_by_dropped_torch"));
    private static Block standing, wall, deadStanding, deadWall;

    static void register()
    {
        standing = LFC.blockOnly("torch", p -> new Standing(properties(p, true)));
        wall = LFC.blockOnly("wall_torch", p -> new Wall(properties(p, true)));
        deadStanding = LFC.blockOnly("dead_torch", p -> new DeadStanding(properties(p, false)));
        deadWall = LFC.blockOnly("dead_wall_torch", p -> new DeadWall(properties(p, false)));
        BerryTickCounter.support(standing);
        BerryTickCounter.support(wall);
        final Item lit = LFC.item("torch", p -> new LitItem(standing, wall, p.useBlockDescriptionPrefix()));
        final Item dead = LFC.item("dead_torch", p -> new StandingAndWallBlockItem(deadStanding, deadWall, Direction.DOWN, p.useBlockDescriptionPrefix()));
        ((StandingAndWallBlockItem) lit).registerBlocks(Item.BY_BLOCK, lit);
        ((StandingAndWallBlockItem) dead).registerBlocks(Item.BY_BLOCK, dead);
    }

    private static Block.Properties properties(Block.Properties p, boolean lit)
    {
        p = p.noCollision().instabreak().sound(BlockSoundSets.WOOD).pushReaction(PushReaction.POPPED);
        return lit ? p.randomTicks().lightLevel(state -> 14) : p;
    }

    /** Relight a dead torch or reset the lifetime of an already lit one. */
    public static boolean light(ServerLevel level, BlockPos pos)
    {
        final BlockState old = level.getBlockState(pos);
        if (old.is(deadStanding))
        {
            if (!level.setBlock(pos, standing.defaultBlockState(), Block.UPDATE_ALL)) return false;
        }
        else if (old.is(deadWall))
        {
            if (!level.setBlock(pos, wall.defaultBlockState().setValue(WallTorchBlock.FACING, old.getValue(WallTorchBlock.FACING)), Block.UPDATE_ALL)) return false;
        }
        else if (!old.is(standing) && !old.is(wall)) return false;
        if (level.getBlockEntity(pos) instanceof BerryTickCounter counter) counter.reset(level);
        return true;
    }

    static boolean extinguish(ServerLevel level, BlockPos pos, BlockState state)
    {
        if (!state.is(wall) && !state.is(standing)) return false;
        return level.setBlockAndUpdate(pos, (state.is(wall) ? deadWall : deadStanding).withPropertiesOf(state));
    }

    private static void placed(Level level, BlockPos pos)
    {
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof BerryTickCounter counter) counter.reset(server);
    }

    static int burnTicks() { return net.dries007.tfc.fabric.config.TFCConfig.SERVER.torchTicks.get(); }
    static boolean burntOut(long now, long lastTick) { int ticks = burnTicks(); return ticks >= 0 && now - lastTick > ticks; }

    private static void burnOut(ServerLevel level, BlockPos pos, BlockState state)
    {
        if (!(level.getBlockEntity(pos) instanceof BerryTickCounter counter)) return;
        if (burntOut(CalendarSystem.playerTicks(level), counter.lastTick()))
        {
            final BlockState next = state.is(wall)
                ? deadWall.defaultBlockState().setValue(WallTorchBlock.FACING, state.getValue(WallTorchBlock.FACING))
                : deadStanding.defaultBlockState();
            level.setBlock(pos, next, Block.UPDATE_ALL);
        }
    }

    private static InteractionResult interact(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand)
    {
        if (held.is(LFC.item("flint_and_pyrite"))) return InteractionResult.PASS;
        final boolean ignition = held.is(Items.FLINT_AND_STEEL) || held.is(Items.FIRE_CHARGE);
        final boolean lightStick = (state.is(standing) || state.is(wall)) && held.is(CAN_BE_LIT);
        if (!ignition && !lightStick) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (level instanceof ServerLevel server && server.mayInteract(player, pos))
        {
            if (ignition && light(server, pos))
            {
                level.playSound(null, pos, held.is(Items.FLINT_AND_STEEL) ? SoundEvents.FLINTANDSTEEL_USE : SoundEvents.FIRECHARGE_USE,
                    SoundSource.BLOCKS, 1f, 1f);
                if (!player.isCreative())
                {
                    if (held.is(Items.FLINT_AND_STEEL)) held.hurtAndBreak(1, player, hand);
                    else held.shrink(1);
                }
            }
            else if (lightStick)
            {
                if (!player.isCreative()) held.shrink(1);
                player.getInventory().placeItemBackInInventory(new ItemStack(LFC.item("torch")), Prediction.SERVER_ONLY);
            }
        }
        return InteractionResult.SUCCESS;
    }

    static final class Standing extends TorchBlock implements EntityBlock
    {
        Standing(Properties p) { super(ParticleTypes.FLAME, p); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BerryTickCounter(pos, state); }
        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity entity, ItemStack stack) { placed(level, pos); }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) { burnOut(level, pos, state); }
        @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
        { return interact(stack, state, level, pos, player, hand); }
    }

    static final class Wall extends WallTorchBlock implements EntityBlock
    {
        Wall(Properties p) { super(ParticleTypes.FLAME, p); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BerryTickCounter(pos, state); }
        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity entity, ItemStack stack) { placed(level, pos); }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) { burnOut(level, pos, state); }
        @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
        { return interact(stack, state, level, pos, player, hand); }
    }

    private static final class DeadStanding extends TorchBlock
    {
        DeadStanding(Properties p) { super(ParticleTypes.FLAME, p); }
        @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {}
        @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData)
        { return new ItemStack(LFC.item("torch")); }
        @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
        { return interact(stack, state, level, pos, player, hand); }
    }

    private static final class DeadWall extends WallTorchBlock
    {
        DeadWall(Properties p) { super(ParticleTypes.FLAME, p); }
        @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {}
        @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData)
        { return new ItemStack(LFC.item("torch")); }
        @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
        { return interact(stack, state, level, pos, player, hand); }
    }

    private static final class LitItem extends StandingAndWallBlockItem
    {
        LitItem(Block floor, Block wall, Properties properties) { super(floor, wall, Direction.DOWN, properties); }
        @Override public InteractionResult useOn(UseOnContext context)
        {
            final Level level = context.getLevel();
            final BlockPos pos = context.getClickedPos();
            final BlockState state = level.getBlockState(pos);
            final Player player = context.getPlayer();
            if (level instanceof ServerLevel server && (player == null || level.mayInteract(player, pos)))
            {
                final var decision = FiremakingTargets.attempt(server, pos, context.getClickedFace(), player, context.getItemInHand(), false, -1f);
                if (decision == TFCEvents.Action.DENY) return InteractionResult.FAIL;
                if (decision == TFCEvents.Action.HANDLED) return InteractionResult.SUCCESS;
            }
            if (state.is(standing) || state.is(wall) || state.is(deadStanding) || state.is(deadWall)) return InteractionResult.SUCCESS;
            return super.useOn(context);
        }
    }

    /** Called after an item entity's normal tick. */
    public static void tickDropped(ItemEntity entity)
    {
        if (!(entity.level() instanceof ServerLevel level) || !entity.isAlive() || !entity.getItem().is(LFC.item("torch"))) return;
        final BlockPos pos = entity.blockPosition();
        final ItemStack stack = entity.getItem().copy();
        if (level.getFluidState(pos).is(FluidTags.WATER))
        {
            final int amount = stack.getCount() > 5 ? 1 + level.getRandom().nextInt(5) : stack.getCount();
            for (int i = 0; i < amount; i++)
            {
                LootFlags.dropBlock(level, pos, standing.defaultBlockState(), LootFlags.BURNT_OUT);
            }
            level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1f, 1f);
            stack.shrink(amount);
            if (stack.isEmpty()) entity.discard(); else entity.setItem(stack);
            return;
        }
        final boolean air = level.isEmptyBlock(pos);
        final BlockPos target = air ? pos.below() : pos;
        final BlockState targetState = level.getBlockState(target);
        if (!targetState.is(DROPPED_IGNITES) || entity.getAge() <= (air ? 20 : 160) || level.getRandom().nextFloat() >= 0.01f) return;
        // A dropped torch is a strong fire starter but cannot create a firepit.
        // Upstream consumes it after the attempt, including when the target cannot ignite.
        FiremakingTargets.start(level, target, Direction.UP, null, true, -1f);
        entity.discard();
    }
}

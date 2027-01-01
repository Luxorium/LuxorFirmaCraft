/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.dries007.tfc.fabric.util.data.Support;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;

final class StonePhysics
{
    private static final TagKey<Block> TRIGGER = TagKey.create(Registries.BLOCK, LFC.id("can_trigger_collapse"));
    private static final TagKey<Block> START = TagKey.create(Registries.BLOCK, LFC.id("can_start_collapse"));
    private static final TagKey<Block> NOT_SOLID = TagKey.create(Registries.BLOCK, LFC.id("not_solid_supporting"));
    private static final TagKey<Block> COLLAPSE = TagKey.create(Registries.BLOCK, LFC.id("can_collapse"));

    static void register()
    {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> StoneConfig.load());
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> {
            if (level instanceof ServerLevel server && state.is(TRIGGER)) tryTrigger(server, pos);
            return true;
        });
        ServerTickEvents.END_LEVEL_TICK.register(StonePhysics::tick);
    }

    /** A support or sideways exit may be in the neighboring chunk; never force it to load. */
    static boolean isAreaLoaded(ServerLevel level, BlockPos pos)
    {
        int radius=Math.max(1,Support.getSupportCheckRange().horizontal());
        return level.hasChunksAt(pos.getX()-radius,pos.getZ()-radius,pos.getX()+radius,pos.getZ()+radius);
    }

    static boolean isSupported(net.minecraft.world.level.Level level, BlockPos pos)
    {
        final Support.SupportRange range = Support.getSupportCheckRange();
        for (BlockPos candidate : BlockPos.betweenClosed(pos.offset(-range.horizontal(), -range.up(), -range.horizontal()),
            pos.offset(range.horizontal(), range.down(), range.horizontal())))
        {
            if (!level.isInsideBuildHeight(candidate)) continue;
            // A support in an unloaded chunk must not be ignored.
            if (!level.isLoaded(candidate)) return true;
            final Support support = Support.get(level.getBlockState(candidate));
            if (support != null && pos.getY() >= candidate.getY() - support.supportDown() && pos.getY() <= candidate.getY() + support.supportUp()
                && Math.abs(pos.getX() - candidate.getX()) <= support.supportHorizontal() && Math.abs(pos.getZ() - candidate.getZ()) <= support.supportHorizontal()) return true;
        }
        return false;
    }

    /** Rock that would fall if something nearby shook it loose. The support check costs the most, so it goes last. */
    static boolean unstable(net.minecraft.world.level.Level level, BlockPos pos)
    {
        final BlockState state = level.getBlockState(pos), below = level.getBlockState(pos.below());
        return state.is(START) && (StoneFalling.canFallThrough(level, pos.below(), below, Direction.DOWN, state)
            || !below.isCollisionShapeFullBlock(level, pos.below()) || below.is(NOT_SOLID)) && !isSupported(level, pos);
    }

    static boolean tryTrigger(ServerLevel level, BlockPos origin)
    {
        if (!StoneConfig.get().collapsing()) return false;
        final var random = level.getRandom();
        if (!level.hasChunksAt(origin.offset(-32, -32, -32), origin.offset(32, 32, 32))) return false;
        final boolean real = random.nextFloat() < StoneConfig.get().triggerChance();
        final boolean fake = !real && random.nextFloat() < StoneConfig.get().fakeChance();
        if (!real && !fake) return false;
        final int rx = (random.nextInt(5) + 4) / 2, ry = (random.nextInt(3) + 2) / 2, rz = (random.nextInt(5) + 4) / 2;
        final List<BlockPos> fakeStarts = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-rx, -ry, -rz), origin.offset(rx, ry, rz)))
        {
            if (pos.equals(origin) || !level.isInsideBuildHeight(pos.below())) continue;
            if (unstable(level, pos))
            {
                if (real) { start(level, pos.immutable()); return true; }
                fakeStarts.add(pos.immutable());
            }
        }
        if (!fakeStarts.isEmpty())
        {
            level.playSound(null, origin, StoneSlide.rockSlideFake, SoundSource.BLOCKS, 1f, 1f);
            final int count = fakeStarts.size() < 4 ? fakeStarts.size() : Math.min(12, 3 + random.nextInt(fakeStarts.size() - 3));
            final List<BlockPos> displayed = new ArrayList<>();
            for (int i = 0; i < count; i++)
            {
                final int index = i + random.nextInt(fakeStarts.size() - i);
                final BlockPos pos = fakeStarts.get(index);
                fakeStarts.set(index, fakeStarts.get(i));
                displayed.add(pos);
                level.levelEvent(null, LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(level.getBlockState(pos)));
            }
            StoneEvents.COLLAPSE.invoker().onCollapse(level, origin.immutable(), List.copyOf(displayed), 0, true);
        }
        return false;
    }

    private static boolean start(ServerLevel level, BlockPos center)
    {
        final int radius = StoneConfig.get().minRadius() + level.getRandom().nextInt(StoneConfig.get().radiusVariance()), radiusSquared = radius * radius;
        final Set<BlockPos> next = new HashSet<>();
        for (BlockPos base : BlockPos.betweenClosed(center.offset(-radius, -4, -radius), center.offset(radius, -4, radius)))
        {
            boolean open = false;
            for (int y = 0; y <= 8; y++)
            {
                final BlockPos pos = base.above(y);
                if (!level.isInsideBuildHeight(pos) || !level.isLoaded(pos)) { open = false; continue; }
                final BlockState state = level.getBlockState(pos);
                if (open && pos.distSqr(center) < radiusSquared && level.getRandom().nextFloat() < StoneConfig.get().propagateChance() && canCollapse(level, state)
                    && collapse(level, pos, state, true))
                {
                    next.add(pos.above());
                    break;
                }
                open = !state.isCollisionShapeFullBlock(level, pos);
            }
        }
        if (next.isEmpty()) return false;
        level.playSound(null, center, StoneSlide.rockSlideLong, SoundSource.BLOCKS, 1f, 1f);
        StoneCollapseData.get(level).add(new StoneCollapseData.Collapse(center, next, radiusSquared));
        StoneEvents.COLLAPSE.invoker().onCollapse(level, center, List.copyOf(next), radiusSquared, false);
        return true;
    }

    private static boolean canCollapse(ServerLevel level, BlockState state)
    {
        return !state.isAir() && (state.is(COLLAPSE) || StoneRecipe.find(level, StoneRecipe.Kind.COLLAPSE, state, null) != null);
    }

    static boolean collapse(ServerLevel level, BlockPos pos, BlockState state)
    {
        return collapse(level, pos, state, false);
    }

    private static boolean collapse(ServerLevel level, BlockPos pos, BlockState state, boolean destroyBelow)
    {
        if (!level.isInsideBuildHeight(pos) || !level.isInsideBuildHeight(pos.below()) || !level.isLoaded(pos) || !level.isLoaded(pos.below()) || level.getBlockState(pos) != state) return false;
        final StoneRecipe recipe = StoneRecipe.find(level, StoneRecipe.Kind.COLLAPSE, state, null);
        if (recipe == null && !state.is(COLLAPSE)) return false;
        final BlockState result = recipe == null ? state : recipe.result().orElse(state);
        if (result.isAir()) return false;
        final BlockPos below = pos.below();
        if (destroyBelow && !StoneFalling.canFallThrough(level, below, level.getBlockState(below), Direction.DOWN, net.minecraft.world.level.block.Blocks.BEDROCK.defaultBlockState()) && !level.destroyBlock(below, true)) return false;
        if (level.getBlockState(pos) != state) return false;
        if (state != result && (!level.setBlock(pos, result, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE) || level.getBlockState(pos) != result)) return false;
        if (StoneFalling.spawn(level, pos, result, 2f, 20, true)) return true;
        if (state != result && level.getBlockState(pos) == result) level.setBlockAndUpdate(pos, state);
        return false;
    }

    private static void tick(ServerLevel level)
    {
        final StoneCollapseData data = StoneCollapseData.get(level);
        final List<StoneCollapseData.Collapse> collapses = data.collapses();
        if (collapses.isEmpty() || level.getRandom().nextInt(10) != 0) return;
        process(level,data);
    }

    /** Process one propagation round. Unloaded positions stay queued for a later round. */
    static void process(ServerLevel level, StoneCollapseData data)
    {
        final List<StoneCollapseData.Collapse> collapses = data.collapses();
        final List<StoneCollapseData.Collapse> following = new ArrayList<>();
        final Set<BlockPos> visited = new HashSet<>();
        boolean changed = false;
        for (StoneCollapseData.Collapse collapse : collapses)
        {
            final Set<BlockPos> next = new HashSet<>();
            final Set<BlockPos> waiting = new HashSet<>();
            for (BlockPos pos : collapse.next())
            {
                if (!level.isInsideBuildHeight(pos) || !level.isInsideBuildHeight(pos.below()) || pos.distSqr(collapse.center()) >= collapse.radiusSquared())
                {
                    changed = true;
                    continue;
                }
                if (!level.isLoaded(pos) || !level.isLoaded(pos.below()))
                {
                    waiting.add(pos);
                    continue;
                }
                changed = true;
                if (!visited.add(pos)) continue;
                final BlockState state = level.getBlockState(pos);
                if (StoneFalling.canFallThrough(level, pos.below(), level.getBlockState(pos.below()), Direction.DOWN, state) && level.getRandom().nextFloat() < StoneConfig.get().propagateChance() && canCollapse(level, state) && collapse(level, pos, state)) next.add(pos.above());
            }
            if (!waiting.isEmpty()) following.add(new StoneCollapseData.Collapse(collapse.center(), waiting, collapse.radiusSquared()));
            if (!next.isEmpty())
            {
                level.playSound(null, collapse.center(), StoneSlide.rockSlideShort, SoundSource.BLOCKS, 0.6f, 1f);
                following.add(new StoneCollapseData.Collapse(collapse.center(), next, collapse.radiusSquared() * 0.8));
            }
        }
        if (changed) data.replace(following);
    }
}

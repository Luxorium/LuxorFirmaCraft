/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

import net.dries007.tfc.common.blocks.wood.BranchDirection;

final class Wood
{
    static final Map<Block, Block> STRIPPED = new IdentityHashMap<>();
    static final EnumProperty<BranchDirection> BRANCH = EnumProperty.create("branch_direction", BranchDirection.class);
    static final TagKey<Item> INEFFICIENT = TagKey.create(Registries.ITEM, LFC.id("inefficient_logging_axes"));

    static void register(Iterable<String> species)
    {
        for (String name : species)
        {
            final String suffix = "/" + name;
            for (String kind : new String[]{"wood", "log"})
            {
                final Block raw = LFC.block("wood/" + kind + suffix, p -> new Log(wood(p)));
                final Block stripped = LFC.block("wood/stripped_" + kind + suffix, p -> new Log(wood(p)));
                STRIPPED.put(raw, stripped);
                FlammableBlockRegistry.getDefaultInstance().add(raw, 5, 5);
                FlammableBlockRegistry.getDefaultInstance().add(stripped, 5, 5);
            }
            final Block leaves = LFC.block("wood/leaves" + suffix, p -> new Leaves(p.mapColor(MapColor.PLANT)
                .strength(0.2f).randomTicks().noOcclusion().sound(BlockSoundSets.GRASS).ignitedByLava()
                .isSuffocating((s, l, pos) -> false).pushReaction(PushReaction.POPPED)));
            FlammableBlockRegistry.getDefaultInstance().add(leaves, 30, 60);
            LFC.block("wood/sapling" + suffix, p -> new WildPlant(p, name));
            LFC.block("wood/twig" + suffix, WildPlant.Twig::new);
            LFC.item("wood/lumber" + suffix, Item::new);
            final String planks = "wood/planks" + suffix;
            final Block base = LFC.block(planks, p -> new Block(wood(p)));
            FlammableBlockRegistry.getDefaultInstance().add(base, 5, 20);
            FlammableBlockRegistry.getDefaultInstance().add(LFC.block(planks + "_stairs", p -> new StairBlock(base.defaultBlockState(), wood(p)) {}), 5, 20);
            FlammableBlockRegistry.getDefaultInstance().add(LFC.block(planks + "_slab", p -> new SlabBlock(wood(p))), 5, 20);
        }
        WoodSawing.register();
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
            final var axe = player.getMainHandItem();
            if (!player.isCreative() && AxeLoggingHelper.shouldLog(level, pos, state, axe))
                AxeLoggingHelper.doLogging(level, pos, player, axe);
        });
    }

    static BlockState bushLeaves(BlockState state) { return state.setValue(Leaves.DISTANCE, 1); }

    private static Properties wood(Properties p)
    {
        return p.mapColor(MapColor.WOOD).strength(2, 3).sound(BlockSoundSets.WOOD).ignitedByLava();
    }

    static final class Log extends RotatedPillarBlock
    {
        Log(Properties properties)
        {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(BRANCH, BranchDirection.NONE));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
        {
            super.createBlockStateDefinition(builder);
            builder.add(BRANCH);
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
        {
            final Block stripped = STRIPPED.get(this);
            if (stripped == null || !stack.is(ItemTags.AXES)) return InteractionResult.PASS;
            if (level instanceof ServerLevel server && server.mayInteract(player, pos))
            {
                level.setBlock(pos, stripped.defaultBlockState().setValue(AXIS, state.getValue(AXIS)).setValue(BRANCH, state.getValue(BRANCH)), UPDATE_ALL);
                level.playSound(null, pos, SoundEvents.AXE_STRIP, SoundSource.BLOCKS, 1f, 1f);
                stack.hurtAndBreak(1, player, hand);
            }
            return InteractionResult.SUCCESS;
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation)
        {
            return super.rotate(state, rotation).setValue(BRANCH, state.getValue(BRANCH).rotate(rotation));
        }

        @Override
        protected BlockState mirror(BlockState state, Mirror mirror)
        {
            return state.setValue(BRANCH, state.getValue(BRANCH).mirror(mirror));
        }
    }

    private static final class Leaves extends Block
    {
        private static final IntegerProperty DISTANCE = IntegerProperty.create("distance", 1, 10);
        private static final BooleanProperty PERSISTENT = BlockStateProperties.PERSISTENT;

        Leaves(Properties p)
        {
            super(p);
            registerDefaultState(defaultBlockState().setValue(DISTANCE, 10).setValue(PERSISTENT, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
        {
            builder.add(DISTANCE, PERSISTENT);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            return defaultBlockState().setValue(PERSISTENT, true);
        }

        @Override
        protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            ticks.scheduleTick(pos, this, 1);
            return state;
        }

        @Override
        protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            int distance = 10;
            for (Direction direction : Direction.values())
            {
                final BlockState other = level.getBlockState(pos.relative(direction));
                if (other.hasProperty(BRANCH)) { distance = 1; break; }
                if (other.hasProperty(DISTANCE)) distance = Math.min(distance, other.getValue(DISTANCE) + 1);
            }
            if (state.getValue(DISTANCE) != distance)
                level.setBlock(pos, state.setValue(DISTANCE, distance), UPDATE_ALL);
        }

        @Override
        protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (!state.getValue(PERSISTENT) && state.getValue(DISTANCE) == 10)
                level.destroyBlock(pos, true);
        }
    }
}

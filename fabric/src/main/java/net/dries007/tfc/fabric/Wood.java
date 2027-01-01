/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import java.util.IdentityHashMap;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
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
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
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
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.FluidState;

import net.dries007.tfc.common.blocks.wood.BranchDirection;

final class Wood
{
    static final Map<Block, Block> STRIPPED = new IdentityHashMap<>();
    static final EnumProperty<BranchDirection> BRANCH = EnumProperty.create("branch_direction", BranchDirection.class);
    static final TagKey<Block> LOGS_THAT_LOG = TagKey.create(Registries.BLOCK, LFC.id("logs_that_log"));
    static final TagKey<Item> INEFFICIENT = TagKey.create(Registries.ITEM, LFC.id("inefficient_logging_axes"));

    static void register(Iterable<String> species)
    {
        final List<Block> saplings = new ArrayList<>();
        for (String name : species)
        {
            final String suffix = "/" + name;
            for (String kind : new String[]{"wood", "log"})
            {
                final Block raw = LFC.block("wood/" + kind + suffix, p -> new Log(logProperties(p, name, kind.equals("log"), 8f)));
                final Block stripped = LFC.block("wood/stripped_" + kind + suffix, p -> new Log(logProperties(p, name, kind.equals("log"), 7.5f)));
                STRIPPED.put(raw, stripped);
                FlammableBlockRegistry.getDefaultInstance().add(raw, 5, 5);
                FlammableBlockRegistry.getDefaultInstance().add(stripped, 5, 5);
            }
            final Block leaves = LFC.block("wood/leaves" + suffix, p -> new Leaves(p.mapColor(MapColor.PLANT)
                .strength(0.5f).randomTicks().noOcclusion().sound(BlockSoundSets.GRASS).ignitedByLava()
                .isSuffocating((s, l, pos) -> false), name));
            FlammableBlockRegistry.getDefaultInstance().add(leaves, 30, 60);
            final Block sapling = LFC.block("wood/sapling" + suffix, p -> new Sapling(p, name));
            saplings.add(sapling);
            final String pottedName = "wood/potted_sapling" + suffix;
            LFC.blockOnly(pottedName, ignored -> new net.minecraft.world.level.block.FlowerPotBlock(sapling,
                Properties.ofFullCopy(net.minecraft.world.level.block.Blocks.POTTED_OAK_SAPLING)
                    .setId(net.minecraft.resources.ResourceKey.create(Registries.BLOCK, LFC.id(pottedName)))));
            final Block twig = LFC.block("wood/twig" + suffix, GroundCover::twig);
            FlammableBlockRegistry.getDefaultInstance().add(sapling, 30, 60);
            FlammableBlockRegistry.getDefaultInstance().add(twig, 60, 100);
            LFC.item("wood/lumber" + suffix, Item::new);
            final Block vertical = LFC.blockOnly("wood/vertical_support" + suffix, p -> new WoodSupport(wood(p, name).strength(1).noOcclusion(), false));
            final Block horizontal = LFC.blockOnly("wood/horizontal_support" + suffix, p -> new WoodSupport(wood(p, name).strength(1).noOcclusion(), true));
            LFC.item("wood/support" + suffix, p -> new StandingAndWallBlockItem(vertical, horizontal, Direction.DOWN, p));
            FlammableBlockRegistry.getDefaultInstance().add(vertical, 5, 5);
            FlammableBlockRegistry.getDefaultInstance().add(horizontal, 5, 5);
            final Block workbench = LFC.block("wood/workbench" + suffix, p -> new WoodWorkbench(wood(p, name).strength(2.5f)));
            FlammableBlockRegistry.getDefaultInstance().add(workbench, 5, 5);
            final String planks = "wood/planks" + suffix;
            final Block base = LFC.block(planks, p -> new Block(wood(p, name).strength(1.5f, 3)));
            FlammableBlockRegistry.getDefaultInstance().add(base, 5, 20);
            FlammableBlockRegistry.getDefaultInstance().add(LFC.block(planks + "_stairs", p -> new StairBlock(base.defaultBlockState(), wood(p, name).strength(1.5f, 3)) {}), 5, 20);
            FlammableBlockRegistry.getDefaultInstance().add(LFC.block(planks + "_slab", p -> new SlabBlock(wood(p, name).strength(1.5f, 3))), 5, 20);
            final BlockSetType set = BlockSetType.DEFAULT_WOOD;
            final WoodType type = new WoodType("tfc:" + name, set);
            final Block door = LFC.block("wood/door" + suffix, p -> new DoorBlock(set, wood(p, name).strength(3).noOcclusion()) {});
            final Block trapdoor = LFC.block("wood/trapdoor" + suffix, p -> new TrapDoorBlock(set, wood(p, name).strength(3).noOcclusion()) {});
            final Block fence = LFC.block("wood/fence" + suffix, p -> new FenceBlock(wood(p, name)));
            final Block logFence = LFC.block("wood/log_fence" + suffix, p -> new FenceBlock(wood(p, name)));
            final Block gate = LFC.block("wood/fence_gate" + suffix, p -> new FenceGateBlock(type, wood(p, name)));
            final Block button = LFC.block("wood/button" + suffix, p -> new ButtonBlock(set, 30, p.noCollision().strength(0.5f).sound(BlockSoundSets.WOOD).ignitedByLava()) {});
            final Block plate = LFC.block("wood/pressure_plate" + suffix, p -> new PressurePlateBlock(set, wood(p, name).noCollision().strength(0.5f)) {});
            for (Block block : new Block[]{door, trapdoor, fence, gate, button, plate})
                FlammableBlockRegistry.getDefaultInstance().add(block, 5, 20);
            FlammableBlockRegistry.getDefaultInstance().add(logFence, 5, 5);
        }
        final Block palmMosaic = LFC.block("wood/planks/palm_mosaic", p -> new Block(wood(p).strength(2, 3)));
        final Block palmMosaicStairs = LFC.block("wood/planks/palm_mosaic_stairs", p -> new StairBlock(palmMosaic.defaultBlockState(), wood(p).strength(2, 3)) {});
        final Block palmMosaicSlab = LFC.block("wood/planks/palm_mosaic_slab", p -> new SlabBlock(wood(p).strength(2, 3)));
        for (Block block : new Block[]{palmMosaic, palmMosaicStairs, palmMosaicSlab}) FlammableBlockRegistry.getDefaultInstance().add(block, 5, 20);
        WoodBookshelf.register(species);
        WoodLectern.register(species);
        WoodCrate.register(species);
        WoodSluice.register(species);
        WoodShelf.register(species);
        WoodToolRack.register(species);
        WoodChest.register(species);
        WoodSigns.register(species);
        WoodVehicles.register(species);
        Barrel.register(species);
        Loom.register(species);
        Sewing.register(species);
        Scribing.register(species);
        Mechanical.register(species);
        MechanicalMotor.register();
        PowerLoom.register();
        TripHammer.register();
        Sapling.type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("sapling"),
            FabricBlockEntityTypeBuilder.create(Sapling.Data::new, saplings.toArray(Block[]::new)).build());
        WoodSawing.register();
        // Respect normal protection callbacks before taking over the break. TFC fells branches
        // first, so a worn axe may break before reaching the block the player targeted.
        final var logging = LFC.id("logging");
        PlayerBlockBreakEvents.BEFORE.addPhaseOrdering(Event.DEFAULT_PHASE, logging);
        PlayerBlockBreakEvents.BEFORE.register(logging, (level, player, pos, state, entity) -> {
            final ItemStack axe = player.getMainHandItem();
            if (player.isCreative() || !(level instanceof ServerLevel server)
                || !(player instanceof net.minecraft.server.level.ServerPlayer lumberjack)
                || !AxeLoggingHelper.shouldLog(level, pos, state, axe)
                || !TFCEvents.LOGGING.invoker().allow(server, pos.immutable(), state, lumberjack, axe))
                return true;
            AxeLoggingHelper.doLogging(level, pos, player, axe);
            return false;
        });
    }

    static BlockState bushLeaves(BlockState state) { return state.setValue(Leaves.DISTANCE, 1); }

    private static Properties wood(Properties p)
    {
        return p.mapColor(MapColor.WOOD).instrument(net.minecraft.world.level.block.state.properties.NoteBlockInstrument.BASS).strength(2, 3).sound(BlockSoundSets.WOOD).ignitedByLava();
    }
    static Properties wood(Properties p,String name) {return wood(p).mapColor(color(name));}
    private static Properties logProperties(Properties p,String name,boolean log,float strength) {
        Properties result=wood(p,name).strength(strength).requiresCorrectToolForDrops();
        if(log)result.mapColor(state->state.getValue(RotatedPillarBlock.AXIS)==Direction.Axis.Y?color(name):bark(name));
        return result;
    }
    static MapColor color(String name) {
        return switch(name) {
            case "acacia" -> MapColor.TERRACOTTA_ORANGE; case "ash" -> MapColor.TERRACOTTA_PINK;
            case "aspen" -> MapColor.TERRACOTTA_GREEN; case "birch" -> MapColor.COLOR_BROWN;
            case "blackwood" -> MapColor.COLOR_BLACK; case "chestnut" -> MapColor.TERRACOTTA_RED;
            case "douglas_fir" -> MapColor.TERRACOTTA_YELLOW; case "hickory" -> MapColor.TERRACOTTA_BROWN;
            case "kapok" -> MapColor.COLOR_PURPLE; case "mangrove","rosewood" -> MapColor.COLOR_RED;
            case "maple","palm" -> MapColor.COLOR_ORANGE; case "pine" -> MapColor.TERRACOTTA_GRAY;
            case "sequoia" -> MapColor.TERRACOTTA_RED; case "spruce" -> MapColor.TERRACOTTA_PINK;
            case "sycamore" -> MapColor.COLOR_YELLOW; case "white_cedar" -> MapColor.TERRACOTTA_WHITE;
            case "willow" -> MapColor.COLOR_GREEN; default -> MapColor.WOOD;
        };
    }
    static MapColor bark(String name) {
        return switch(name) {
            case "acacia","rosewood" -> MapColor.TERRACOTTA_LIGHT_GRAY; case "ash" -> MapColor.TERRACOTTA_ORANGE;
            case "aspen","birch" -> MapColor.TERRACOTTA_WHITE; case "blackwood","kapok","mangrove","palm","oak","willow" -> MapColor.COLOR_BROWN;
            case "chestnut" -> MapColor.COLOR_LIGHT_GREEN; case "douglas_fir" -> MapColor.TERRACOTTA_BROWN;
            case "hickory","pine" -> MapColor.COLOR_GRAY; case "maple" -> MapColor.TERRACOTTA_GRAY;
            case "sequoia" -> MapColor.TERRACOTTA_RED; case "spruce" -> MapColor.TERRACOTTA_BLACK;
            case "sycamore" -> MapColor.TERRACOTTA_LIGHT_GREEN; case "white_cedar" -> MapColor.TERRACOTTA_LIGHT_GRAY;
            default -> MapColor.COLOR_BROWN;
        };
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

    static boolean isLeaves(BlockState state) { return state.getBlock() instanceof Leaves; }

    private static final class Leaves extends Block implements WoodWater, FoliageBlock
    {
        private static final IntegerProperty DISTANCE = IntegerProperty.create("distance", 1, 10);
        private static final BooleanProperty PERSISTENT = BlockStateProperties.PERSISTENT;
        private final String species;

        Leaves(Properties p, String species)
        {
            super(p);
            this.species = species;
            registerDefaultState(defaultBlockState().setValue(DISTANCE, 1).setValue(PERSISTENT, false).setValue(WoodWater.FLUID, WoodWater.Content.EMPTY));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
        {
            builder.add(DISTANCE, PERSISTENT, WoodWater.FLUID);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            return defaultBlockState().setValue(PERSISTENT, context.getPlayer() != null)
                .setValue(WoodWater.FLUID, WoodWater.of(context.getLevel().getFluidState(context.getClickedPos())));
        }

        @Override
        protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            final FluidState fluid = WoodWater.fluid(state);
            if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
            final int distance = (neighbor.is(net.minecraft.tags.BlockTags.LOGS) ? 0 : neighbor.is(this) ? neighbor.getValue(DISTANCE) : 9) + 1;
            if (distance != 1 || state.getValue(DISTANCE) != distance) ticks.scheduleTick(pos, this, 1);
            return state;
        }

        @Override
        protected FluidState getFluidState(BlockState state)
        {
            return WoodWater.fluid(state);
        }

        @Override
        protected net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, net.minecraft.world.phys.shapes.CollisionContext context)
        {
            return net.minecraft.world.phys.shapes.Shapes.empty();
        }

        @Override
        protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            int distance = 10;
            for (Direction direction : Direction.values())
            {
                final BlockState other = level.getBlockState(pos.relative(direction));
                if (other.is(net.minecraft.tags.BlockTags.LOGS)) { distance = 1; break; }
                if (other.is(this)) distance = Math.min(distance, other.getValue(DISTANCE) + 1);
            }
            if (distance == 10 && !state.getValue(PERSISTENT))
            {
                if (!TFCConfig.SERVER.enableLeavesDecaySlowly.get()) decay(state, level, pos, random);
                else if (state.getValue(DISTANCE) != 10) level.setBlockAndUpdate(pos, state.setValue(DISTANCE, 10));
            }
            else if (distance == 10)
            {
                level.setBlock(pos, state.setValue(DISTANCE, 9), UPDATE_ALL);
            }
            else if (state.getValue(DISTANCE) != distance)
                level.setBlock(pos, state.setValue(DISTANCE, distance), UPDATE_ALL);
        }

        @Override
        protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (!state.getValue(PERSISTENT) && state.getValue(DISTANCE) == 10)
                decay(state, level, pos, random);
            else if (random.nextFloat() < 0.0005f && !state.getValue(PERSISTENT))
            {
                final java.time.Month month = PlantRegrowth.month(level, pos);
                if (month == java.time.Month.SEPTEMBER || month == java.time.Month.OCTOBER || month == java.time.Month.NOVEMBER)
                    fallen(level, pos, random, true);
            }
        }

        @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random)
        { ParticlesClient.animateLeaves(state, level, pos, random, state.getValue(PERSISTENT)); }

        @Override protected void entityInside(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.Entity entity,
            net.minecraft.world.entity.InsideBlockEffectApplier effects, boolean inside)
        { MovementSlow.insideLeaves(level, entity); }

        private void decay(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            level.setBlock(pos, state.getFluidState().createLegacyBlock(), UPDATE_ALL);
            if (random.nextFloat() < 0.01f) fallen(level, pos, random, false);
            Particles.leaves(level, pos, random);
        }

        private void fallen(ServerLevel level, BlockPos pos, RandomSource random, boolean onlyAir)
        {
            final BlockState twig = LFC.block("wood/twig/" + species).defaultBlockState();
            final BlockState leaf = LFC.block("wood/fallen_leaves/" + species).defaultBlockState();
            final BlockPos.MutableBlockPos cursor = pos.mutable();
            BlockState current = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
            for (int i = 0; i < 15 && (current.is(net.minecraft.tags.BlockTags.LEAVES) || current.canBeReplaced()); i++)
            {
                cursor.move(0, -1, 0);
                current = level.getBlockState(cursor);
            }
            cursor.move(0, 1, 0);
            current = level.getBlockState(cursor);
            if (!current.canBeReplaced()) return;
            final BlockState placed = random.nextFloat() < 0.5f ? leaf : twig;
            if (placed.canSurvive(level, cursor) && (!onlyAir || current.isAir())) level.setBlockAndUpdate(cursor, placed);
        }
    }
}

/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class BerryPlants
{
    static long growthTicks(String name)
    {
        // Zero allows the next tick to advance without dividing by zero during catch-up.
        return Math.max(1, name.equals("banana") ? TFCConfig.SERVER.bananaPlantGrowthTicks.get() : TFCConfig.SERVER.berryBushGrowthTicks.get());
    }
    static final List<String> SPREADING = List.of("blackberry", "blueberry", "elderberry", "raspberry");
    static final List<String> TREES = List.of("cherry", "green_apple", "lemon", "olive", "orange", "peach", "plum", "red_apple");
    static final List<String> STATIONARY = List.of("snowberry", "bunchberry", "gooseberry", "cloudberry", "strawberry", "wintergreen_berry", "cranberry");
    private static final net.minecraft.tags.TagKey<Block> THORNY = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, LFC.id("thorny_bushes"));
    private static final net.minecraft.tags.TagKey<Block> BUSH_GROUND = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, LFC.id("bush_plantable_on"));
    static final net.minecraft.tags.TagKey<Block> SPREADING_BUSHES = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, LFC.id("spreading_bushes"));
    static final IntegerProperty STAGE = IntegerProperty.create("stage", 0, 2);
    static final EnumProperty<Life> LIFE = EnumProperty.create("lifecycle", Life.class);
    static final EnumProperty<Direction> FACING = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
    static BlockEntityType<BerryData> berryType, branchType;
    enum Life implements StringRepresentable
    {
        DORMANT, HEALTHY, FLOWERING, FRUITING;
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
        Life toward(Life target) { return target.ordinal() < ordinal() ? target : target.ordinal() > ordinal() ? values()[ordinal() + 1] : this; }
    }

    static void register()
    {
        final List<Block> berries = new ArrayList<>(), branches = new ArrayList<>();
        for (String name : SPREADING)
        {
            berries.add(LFC.block("plant/" + name + "_bush", p -> new Bush(p, name, false)));
            berries.add(LFC.blockOnly("plant/" + name + "_bush_cane", p -> new Cane(p, name)));
        }
        for (String name : STATIONARY)
            berries.add(name.equals("cranberry") ? LFC.block("plant/cranberry_bush", CranberryBush::new)
                : LFC.block("plant/" + name + "_bush", p -> new Bush(p, name, false)));
        for (String name : TREES)
        {
            LFC.blockOnly("plant/" + name + "_branch", p -> new BerryBranch(p, name, false));
            branches.add(LFC.blockOnly("plant/" + name + "_growing_branch", p -> new BerryBranch.Growing(p, name)));
            berries.add(LFC.block("plant/" + name + "_leaves", p -> new BerryBranch.Leaves(p, name)));
            branches.add(LFC.block("plant/" + name + "_sapling", p -> new BerryBranch.Sapling(p, name)));
        }
        berries.add(LFC.blockOnly("plant/banana_plant", BananaPlants.Plant::new));
        branches.add(LFC.block("plant/banana_sapling", BananaPlants.Sapling::new));
        Block deadBanana = LFC.blockOnly("plant/dead_banana_plant", BananaPlants.Dead::new);
        BerryTickCounter.support(deadBanana);
        Block deadBush = LFC.blockOnly("plant/dead_berry_bush", p -> new BerryDead(p, false));
        Block deadCane = LFC.blockOnly("plant/dead_cane", BerryDead.Cane::new);
        BerryTickCounter.support(deadBush);
        BerryTickCounter.support(deadCane);
        BerryTickCounter.register();
        for (String thorny : List.of("raspberry", "blackberry"))
            net.fabricmc.fabric.api.registry.LandPathTypeRegistry.register(LFC.block("plant/" + thorny + "_bush"), net.minecraft.world.level.pathfinder.PathType.DAMAGING, null);
        berryType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("berry_bush"),
            FabricBlockEntityTypeBuilder.create((pos, state) -> new BerryData(berryType, pos, state), berries.toArray(Block[]::new)).build());
        branchType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("tick_counting_branch"),
            FabricBlockEntityTypeBuilder.create((pos, state) -> new BerryData(branchType, pos, state), branches.toArray(Block[]::new)).build());
    }

    static boolean soil(BlockState state)
    {
        final String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return state.is(BUSH_GROUND) || state.is(BlockTags.DIRT) || path.startsWith("dirt/") || path.startsWith("grass/")
            || path.startsWith("clay/") || path.startsWith("clay_grass/") || path.startsWith("farmland/");
    }

    static Life season(String name, ServerLevel level, BlockPos pos)
    {
        return season(name, CalendarSystem.now(level), pos);
    }

    /** One letter for each month from January: dormant, healthy, flowering or ripe. */
    static String months(String name)
    {
        return switch (name)
        {
            case "blackberry" -> "dhhhhffrdddd";
            case "blueberry", "elderberry" -> "ddhhhhffrddd";
            case "raspberry" -> "dddhhhhffrdd";
            case "strawberry" -> "ffrddddddhhh";
            case "snowberry" -> "ddhhhhffrddd";
            case "bunchberry" -> "ddddhhhffrdd";
            case "gooseberry", "cranberry" -> "dddhhhhffrdd";
            case "cloudberry" -> "dhhhhfffrddd";
            case "wintergreen_berry" -> "ddddhhhhhffr";
            case "cherry", "peach" -> "hhhffrdddddh";
            case "lemon" -> "dhhhhffrdddd";
            case "orange", "banana" -> "ddhhhhffrddd";
            case "plum" -> "hhhhffrddddd";
            default -> "ddhhhhhffrdd";
        };
    }
    static boolean isBush(String name) { return SPREADING.contains(name) || STATIONARY.contains(name); }
    static boolean isTree(String name) { return TREES.contains(name) || name.equals("banana"); }

    static Life season(String name, CalendarDate date, BlockPos pos)
    {
        final int month = date.localMonth(pos.getZ()).getValue() - 1;
        return switch (months(name).charAt(month)) { case 'h' -> Life.HEALTHY; case 'f' -> Life.FLOWERING; case 'r' -> Life.FRUITING; default -> Life.DORMANT; };
    }

    static BlockState cycle(BlockState state, ServerLevel level, BlockPos pos, String name, BerryData data)
    {
        Life current = state.getValue(LIFE), expected = season(name, level, pos);
        final boolean tree = TREES.contains(name) || name.equals("banana");
        Life next = expected == Life.DORMANT || !BerryClimate.suitable(level, name, tree, data.stem, data.stem.below())
            ? Life.DORMANT : current.toward(expected);
        if (next == Life.FLOWERING && CalendarSystem.playerTicks(level) - data.picked <= TFCConfig.SERVER.fruitPickBloomDelayTicks.get()) next = current;
        return state.setValue(LIFE, next);
    }

    static int elapsedGrowthCycles(String name, ServerLevel level, BlockPos pos, BerryData data)
    {
        final long now = CalendarSystem.playerTicks(level), elapsed = now - data.tick;
        final long duration = growthTicks(name);
        if (elapsed < duration) return 0;
        final int maximum = (int) Math.min(8L, elapsed / duration);
        final CalendarDate date = CalendarSystem.now(level);
        int cycles = 0;
        if (elapsed >= 8L * date.daysInMonth() * CalendarDate.DAY) cycles = 8;
        else
        {
            final var server = level.getServer();
            final float rate = server.clockManager().getInstance(server.registryAccess().getOrThrow(net.minecraft.world.clock.WorldClocks.OVERWORLD)).rate();
            long simulated = data.tick;
            boolean reverse = false;
            while (cycles < maximum && simulated < now)
            {
                final long calendar = date.ticks() + (long) (rate * (simulated - now));
                if (season(name, new CalendarDate(calendar, date.daysInMonth()), pos) == Life.DORMANT) { reverse = true; break; }
                cycles++; simulated += duration;
            }
            if (reverse)
            {
                simulated = now;
                while (cycles < maximum && simulated > data.tick)
                {
                    final long calendar = date.ticks() + (long) (rate * (simulated - now));
                    if (season(name, new CalendarDate(calendar, date.daysInMonth()), pos) == Life.DORMANT) break;
                    cycles++; simulated -= duration;
                }
            }
        }
        data.tick = now;
        data.setChanged();
        return cycles;
    }

    private static void carryGrowth(BerryData data, ServerLevel level, int cycles, int growths)
    {
        data.tick = CalendarSystem.playerTicks(level) - (long) (cycles - 1) * Math.max(1, TFCConfig.SERVER.berryBushGrowthTicks.get());
        data.growths = growths;
        data.setChanged();
    }

    static InteractionResult pick(BlockState state, Level level, BlockPos pos, Player player, String name)
    {
        if (state.getValue(LIFE) != Life.FRUITING) return InteractionResult.PASS;
        if (level instanceof ServerLevel server)
        {
            player.getInventory().placeItemBackInInventory(new ItemStack(LFC.item("food/" + name)), net.minecraft.util.Prediction.SERVER_ONLY);
            picked(server, pos, state);
            level.playSound(null, pos, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.PLAYERS, 1, server.getRandom().nextFloat() + 1f);
        }
        return InteractionResult.SUCCESS;
    }
    static void picked(ServerLevel level, BlockPos pos, BlockState state)
    {
        if (level.getBlockEntity(pos) instanceof BerryData data) { data.picked = CalendarSystem.playerTicks(level); data.setChanged(); }
        level.setBlockAndUpdate(pos, state.setValue(LIFE, Life.HEALTHY));
    }

    static class Bush extends Block implements EntityBlock
    {
        final String name;
        final boolean cane;
        Bush(Properties properties, String name, boolean cane)
        {
            super(properties.noCollision().noOcclusion().mapColor(net.minecraft.world.level.material.MapColor.PLANT).strength(0.6f).sound(BlockSoundSets.SWEET_BERRY_BUSH).randomTicks());
            this.name = name; this.cane = cane;
            BlockState initial = defaultBlockState().setValue(LIFE, Life.HEALTHY).setValue(STAGE, 0);
            registerDefaultState(cane ? initial.setValue(FACING, Direction.NORTH) : initial);
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b)
        {
            b.add(LIFE, STAGE);
            // The subclass fields are not initialized while Block constructs its state definition.
            if (this instanceof CaneMarker) b.add(FACING);
        }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BerryData(berryType, pos, state); }
        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity entity, ItemStack stack)
        {
            if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof BerryData data)
            {
                data.tick = data.picked = CalendarSystem.playerTicks(server); data.stem = pos; data.setChanged();
            }
        }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            if (!canSurvive(state, level, pos)) ticks.scheduleTick(pos, this, 1);
            return state;
        }
        @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (!canSurvive(state, level, pos)) level.destroyBlock(pos, true);
            else grow(state, level, pos, random);
        }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            if (state.hasProperty(FACING))
            {
                BlockState support = level.getBlockState(pos.relative(state.getValue(FACING).getOpposite()));
                return support.is(SPREADING_BUSHES) || support.getBlock() instanceof Bush || support.getBlock() instanceof BerryDead;
            }
            BlockState below = level.getBlockState(pos.below());
            return soil(below) || (!STATIONARY.contains(name) && below.getBlock() == this && below.getValue(STAGE) > 0);
        }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
        {
            if (!state.hasProperty(FACING)) return STATIONARY.contains(name) ? box(2, 0, 2, 14, 8, 14) : state.getValue(STAGE) == 2 ? Shapes.block() : box(2, 0, 2, 14, 16, 14);
            return switch (state.getValue(FACING)) { case NORTH -> box(0,3,8,16,12,16); case SOUTH -> box(0,3,0,16,12,8); case WEST -> box(8,3,0,16,12,16); default -> box(0,3,0,8,12,16); };
        }
        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context)
        {
            if (context.getLevel() instanceof ServerLevel server)
                return defaultBlockState().setValue(LIFE, season(name, server, context.getClickedPos()) == Life.DORMANT ? Life.DORMANT : Life.HEALTHY);
            return defaultBlockState();
        }
        @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData)
        { return cane ? new ItemStack(LFC.block("plant/" + name + "_bush")) : super.getCloneItemStack(level, pos, state, includeData); }
        @Override protected void entityInside(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.Entity entity,
            net.minecraft.world.entity.InsideBlockEffectApplier effects, boolean inside)
        {
            if (level instanceof ServerLevel server && state.is(THORNY) && !(entity instanceof net.minecraft.world.entity.item.ItemEntity))
                entity.hurtServer(server, server.damageSources().sweetBerryBush(), 0.5f);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) { return pick(state, level, pos, player, name); }
        @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) { return pick(state, level, pos, player, name); }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            grow(state, level, pos, random);
        }

        private void grow(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (!(level.getBlockEntity(pos) instanceof BerryData data)) return;
            final BlockPos root = STATIONARY.contains(name) ? data.stem.below() : data.stem;
            if (!BerryClimate.suitable(level, name, false, data.stem, root))
            {
                BlockState dead = LFC.block(cane ? "plant/dead_cane" : "plant/dead_berry_bush").defaultBlockState().setValue(STAGE, state.getValue(STAGE));
                if (cane) dead = dead.setValue(FACING, state.getValue(FACING));
                level.setBlockAndUpdate(pos, dead);
                return;
            }
            if (this instanceof CranberryBush && state.getValue(CranberryBush.FLUID) == GroundFluidBlock.Content.EMPTY)
            {
                if (state.getValue(LIFE) != Life.DORMANT) level.setBlockAndUpdate(pos, state.setValue(LIFE, Life.DORMANT));
                return;
            }
            final BlockState next = cycle(state, level, pos, name, data);
            if (state != next) level.setBlockAndUpdate(pos, next);
            if (next.getValue(LIFE) == Life.DORMANT || data.growths <= 0) return;
            final int cycles = elapsedGrowthCycles(name, level, pos, data);
            if (cycles <= 0) return;
            final int stage = next.getValue(STAGE), growths = data.growths - 1;
            if (stage == 0 || cane && stage == 1 || STATIONARY.contains(name) && stage == 1)
            {
                carryGrowth(data, level, cycles, growths);
                level.setBlockAndUpdate(pos, next.setValue(STAGE, stage + 1));
                if (cycles > 1) level.scheduleTick(pos, this, 1);
                return;
            }
            if (!cane && !STATIONARY.contains(name) && stage == 1)
            {
                Direction direction = Direction.Plane.HORIZONTAL.getRandomDirection(random);
                BlockPos target = pos.relative(direction);
                if (level.isEmptyBlock(target))
                {
                    carryGrowth(data, level, cycles, growths);
                    BlockState newCane = LFC.block("plant/" + name + "_bush_cane").defaultBlockState()
                        .setValue(FACING, direction).setValue(LIFE, next.getValue(LIFE));
                    level.setBlockAndUpdate(target, newCane);
                    if (level.getBlockEntity(target) instanceof BerryData child)
                    {
                        child.stem = data.stem; child.tick = data.tick; child.growths = data.growths; child.setChanged();
                        if (cycles > 1) level.scheduleTick(target, newCane.getBlock(), 1);
                    }
                    boolean stop = true;
                    if (random.nextBoolean())
                    {
                        int count = 0;
                        for (BlockPos nearby : BlockPos.betweenClosed(pos.offset(-2, 0, -2), pos.offset(2, 1, 2)))
                            if (level.getBlockState(nearby).getBlock() == this) count++;
                        stop = count <= 10;
                    }
                    if (stop) level.setBlockAndUpdate(pos, next.setValue(STAGE, 2));
                    if (cycles > 1) level.scheduleTick(pos, this, 1);
                }
                else
                {
                    int maxHeight = switch (name) { case "blackberry" -> 4; case "blueberry" -> 2; default -> 3; };
                    int height = 1;
                    while (height < maxHeight && level.getBlockState(pos.below(height)).is(SPREADING_BUSHES)) height++;
                    BlockPos above = pos.above();
                    if (height < maxHeight && level.isEmptyBlock(above))
                    {
                        carryGrowth(data, level, cycles, growths);
                        level.setBlockAndUpdate(above, next);
                        if (level.getBlockEntity(above) instanceof BerryData child)
                        { child.stem = data.stem; child.tick = data.tick; child.growths = growths; child.setChanged(); if (cycles > 1) level.scheduleTick(above, this, 1); }
                        level.setBlockAndUpdate(pos, next.setValue(STAGE, 2));
                        if (cycles > 1) level.scheduleTick(pos, this, 1);
                    }
                }
                return;
            }
            if (STATIONARY.contains(name))
            {
                int count = 0;
                for (BlockPos nearby : BlockPos.betweenClosed(pos.offset(-2, -1, -2), pos.offset(2, 1, 2)))
                    if (level.getBlockState(nearby).getBlock() == this) count++;
                if (count <= 3)
                {
                    for (int tries = 0; tries < 3; tries++)
                    {
                        BlockPos target = pos.offset(random.nextInt(3) - random.nextInt(3), 0, random.nextInt(3) - random.nextInt(3));
                        BlockState childState = defaultBlockState().setValue(LIFE, Life.HEALTHY);
                        if (this instanceof CranberryBush)
                        {
                            final BlockState current=level.getBlockState(target);
                            final var fluid=GroundFluidBlock.Content.of(current.getFluidState());
                            if (fluid==null || (fluid!=GroundFluidBlock.Content.EMPTY && !fluid.fresh()) || !current.isAir() && !current.is(current.getFluidState().createLegacyBlock().getBlock())) continue;
                            childState=childState.setValue(CranberryBush.FLUID,fluid);
                        }
                        else if (!level.isEmptyBlock(target)) continue;
                        if (!childState.canSurvive(level, target)) continue;
                        level.setBlockAndUpdate(target, childState);
                        if (level.getBlockEntity(target) instanceof BerryData child)
                        {
                            carryGrowth(child, level, cycles, growths - random.nextInt(1, 3));
                            if (cycles > 1) level.scheduleTick(target, this, 1);
                        }
                        break;
                    }
                }
                return;
            }
            if (cane)
            {
                Block bush = LFC.block("plant/" + name + "_bush");
                BlockState replace = bush.defaultBlockState().setValue(STAGE, 1).setValue(LIFE, next.getValue(LIFE));
                if (replace.canSurvive(level, pos))
                {
                    level.setBlockAndUpdate(pos, replace);
                    if (level.getBlockEntity(pos) instanceof BerryData child)
                    {
                        child.stem = pos; carryGrowth(child, level, cycles, growths);
                        if (cycles > 1) level.scheduleTick(pos, bush, 1);
                    }
                }
            }
        }
    }
    interface CaneMarker {}
    static final class Cane extends Bush implements CaneMarker
    {
        Cane(Properties properties, String name) { super(properties, name, true); }
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Locale;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The three placed climate instruments and their upstream redstone behavior. */
public final class ClimateInstruments
{
    public static final IntegerProperty POWER = BlockStateProperties.POWER;
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final EnumProperty<ClockMode> CLOCK_MODE = EnumProperty.create("clock_mode", ClockMode.class);
    private static final BooleanProperty THERMOMETER_ATTACHED = BooleanProperty.create("thermometer_attached");
    private static final BooleanProperty ATTACHED_WIND_DEVICES = BooleanProperty.create("attached_wind_devices");
    private static final TagKey<Block> CLOCK_READABLE = TagKey.create(Registries.BLOCK, LFC.id("clock_readable"));
    private static final TagKey<Block> THERMOMETER_READABLE = TagKey.create(Registries.BLOCK, LFC.id("thermometer_readable"));
    public static BlockEntityType<Data> ANEMOMETER_TYPE, CLOCK_TYPE, THERMOMETER_TYPE;

    public enum ClockMode implements StringRepresentable
    {
        HOUR, MONTH, TIMER;
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    static void register()
    {
        Block wind = LFC.block("anemometer", Wind::new);
        Block clock = LFC.block("calendar_clock", Clock::new);
        Block thermometer = LFC.block("thermometer", Thermometer::new);
        ANEMOMETER_TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("anemometer"),
            FabricBlockEntityTypeBuilder.create((pos, state) -> new Data(ANEMOMETER_TYPE, pos, state), wind).build());
        CLOCK_TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("calendar_clock"),
            FabricBlockEntityTypeBuilder.create((pos, state) -> new Data(CLOCK_TYPE, pos, state), clock).build());
        THERMOMETER_TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("thermometer"),
            FabricBlockEntityTypeBuilder.create((pos, state) -> new Data(THERMOMETER_TYPE, pos, state), thermometer).build());
    }

    private abstract static class Instrument extends BaseEntityBlock
    {
        Instrument(Properties p) { super(p.strength(3f).requiresCorrectToolForDrops().noOcclusion()); }
        abstract BlockEntityType<Data> entityType();
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Data(entityType(), pos, state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type)
        { return level.isClientSide() ? null : createTickerHelper(type, entityType(), Data::tick); }
        @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
        @Override protected boolean isSignalSource(BlockState state) { return true; }
        @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) { return state.getValue(POWER); }
    }

    private static final class Wind extends Instrument
    {
        Wind(Properties p) { super(p); registerDefaultState(defaultBlockState().setValue(POWER, 0).setValue(ATTACHED_WIND_DEVICES, false)); }
        @Override BlockEntityType<Data> entityType() { return ANEMOMETER_TYPE; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(POWER, ATTACHED_WIND_DEVICES); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(ATTACHED_WIND_DEVICES, isVane(c.getLevel().getBlockState(c.getClickedPos().above()))); }
        @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p) { return Block.canSupportCenter(l, p.below(), Direction.UP); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c)
        { return box(6, 0, 6, 10, s.getValue(ATTACHED_WIND_DEVICES) ? 16 : 8, 10); }
        @Override protected int getDirectSignal(BlockState s, BlockGetter l, BlockPos p, Direction side) { return side == Direction.UP ? s.getValue(POWER) : 0; }
        @Override protected BlockState updateShape(BlockState s, LevelReader l, ScheduledTickAccess ticks, BlockPos p, Direction side, BlockPos q, BlockState neighbor, RandomSource r)
        {
            if (side == Direction.DOWN && !canSurvive(s, l, p)) return Blocks.AIR.defaultBlockState();
            return side == Direction.UP ? s.setValue(ATTACHED_WIND_DEVICES, isVane(neighbor)) : s;
        }
    }

    private static boolean isVane(BlockState state)
    {
        return LFC.id("vane").equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    private static final class Clock extends Instrument
    {
        Clock(Properties p) { super(p); registerDefaultState(defaultBlockState().setValue(POWER, 0).setValue(FACING, Direction.UP).setValue(CLOCK_MODE, ClockMode.HOUR)); }
        @Override BlockEntityType<Data> entityType() { return CLOCK_TYPE; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(POWER, FACING, CLOCK_MODE); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c)
        {
            for (Direction side : c.getNearestLookingDirections())
            {
                BlockState state = defaultBlockState().setValue(FACING, side.getOpposite());
                if (canSurvive(state, c.getLevel(), c.getClickedPos())) return state;
            }
            return null;
        }
        @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p)
        { Direction side = s.getValue(FACING); BlockPos support = p.relative(side.getOpposite()); BlockState b = l.getBlockState(support); return b.is(CLOCK_READABLE) || b.isFaceSturdy(l, support, side); }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player player, BlockHitResult hit)
        {
            if (!player.mayBuild()) return InteractionResult.PASS;
            if (!l.isClientSide())
            {
                Direction back = s.getValue(FACING).getOpposite();
                boolean timer = l.getBlockState(p.relative(back)).is(CLOCK_READABLE) || l.getBlockState(p.relative(back, 2)).is(CLOCK_READABLE);
                ClockMode mode = s.getValue(CLOCK_MODE);
                mode = mode == ClockMode.HOUR ? ClockMode.MONTH : mode == ClockMode.MONTH && timer ? ClockMode.TIMER : ClockMode.HOUR;
                l.setBlockAndUpdate(p, s.setValue(CLOCK_MODE, mode));
            }
            return InteractionResult.SUCCESS;
        }
        @Override protected int getDirectSignal(BlockState s, BlockGetter l, BlockPos p, Direction side)
        { return side == s.getValue(FACING) && s.getValue(CLOCK_MODE) != ClockMode.TIMER ? s.getValue(POWER) : 0; }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c)
        { return switch (s.getValue(FACING)) { case UP -> box(1, 0, 1, 15, 2, 15); case DOWN -> box(1, 14, 1, 15, 16, 15); case NORTH -> box(1, 1, 14, 15, 15, 16); case SOUTH -> box(1, 1, 0, 15, 15, 2); case EAST -> box(0, 1, 1, 2, 15, 15); case WEST -> box(14, 1, 1, 16, 15, 15); }; }
        @Override protected BlockState updateShape(BlockState s, LevelReader l, ScheduledTickAccess t, BlockPos p, Direction side, BlockPos q, BlockState n, RandomSource r)
        { return side == s.getValue(FACING).getOpposite() && !canSurvive(s, l, p) ? Blocks.AIR.defaultBlockState() : s; }
    }

    private static final class Thermometer extends Instrument
    {
        Thermometer(Properties p) { super(p); registerDefaultState(defaultBlockState().setValue(POWER, 0).setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH).setValue(THERMOMETER_ATTACHED, false)); }
        @Override BlockEntityType<Data> entityType() { return THERMOMETER_TYPE; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(POWER, BlockStateProperties.HORIZONTAL_FACING, THERMOMETER_ATTACHED); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c)
        {
            for (Direction side : c.getNearestLookingDirections())
            {
                if (side.getAxis().isVertical()) continue;
                Direction facing = side.getOpposite();
                BlockState state = defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
                if (canSurvive(state, c.getLevel(), c.getClickedPos())) return state.setValue(THERMOMETER_ATTACHED, c.getLevel().getBlockState(c.getClickedPos().relative(side)).is(THERMOMETER_READABLE));
            }
            return null;
        }
        @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p)
        { Direction side = s.getValue(BlockStateProperties.HORIZONTAL_FACING); BlockPos support = p.relative(side.getOpposite()); BlockState b = l.getBlockState(support); return b.is(THERMOMETER_READABLE) || b.isFaceSturdy(l, support, side); }
        @Override protected int getDirectSignal(BlockState s, BlockGetter l, BlockPos p, Direction side)
        { return side == s.getValue(BlockStateProperties.HORIZONTAL_FACING) && !s.getValue(THERMOMETER_ATTACHED) ? s.getValue(POWER) : 0; }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c)
        { return switch (s.getValue(BlockStateProperties.HORIZONTAL_FACING)) { case SOUTH -> box(4,1,0,12,15,2); case EAST -> box(0,1,4,2,15,12); case WEST -> box(14,1,4,16,15,12); default -> box(4,1,14,12,15,16); }; }
        @Override protected BlockState updateShape(BlockState s, LevelReader l, ScheduledTickAccess t, BlockPos p, Direction side, BlockPos q, BlockState n, RandomSource r)
        { return side == s.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite() && !canSurvive(s, l, p) ? Blocks.AIR.defaultBlockState() : s; }
    }

    public static final class Data extends BlockEntity
    {
        Data(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
        static void tick(Level world, BlockPos pos, BlockState state, Data data)
        {
            if (!(world instanceof ServerLevel level)) return;
            int interval = state.getBlock() instanceof Clock ? 20 : 40;
            if (level.getGameTime() % interval != 0) return;
            int power;
            if (state.getBlock() instanceof Wind) power = Math.clamp((int) Math.floor(wind(level, pos) * 16), 0, 15);
            else if (state.getBlock() instanceof Thermometer)
            {
                float value;
                if (state.getValue(THERMOMETER_ATTACHED))
                {
                    BlockEntity attached = level.getBlockEntity(pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite()));
                    value = attached instanceof FirepitData pit ? pit.grillTemperature() : attached instanceof ForgeData forge ? forge.meters.get(0)
                        : attached instanceof CrucibleData crucible ? crucible.temperature() : 0;
                    power = (int) Math.floor(Math.clamp(value / 1600f, 0f, 1f) * 15);
                }
                else { value = SurvivalClimate.temperature(level, pos); power = (int) Math.floor(Math.clamp((value + 40f) / 80f, 0f, 1f) * 15); }
            }
            else
            {
                CalendarDate date = CalendarSystem.now(level);
                BlockEntity timer = timerTarget(level, pos, state.getValue(FACING));
                if (state.getValue(CLOCK_MODE) == ClockMode.TIMER && !(timer instanceof BarrelData) && !(timer instanceof ForgeBloomeryData))
                {
                    state = state.setValue(CLOCK_MODE, ClockMode.HOUR);
                    level.setBlockAndUpdate(pos, state);
                }
                power = switch (state.getValue(CLOCK_MODE)) {
                    case HOUR -> date.hour() % 12;
                    case MONTH -> date.month().getValue() - 1;
                    case TIMER -> timer instanceof BarrelData barrel ? barrel.timerSignal() : ((ForgeBloomeryData) timer).timerSignal();
                };
            }
            if (power != state.getValue(POWER))
            {
                level.setBlockAndUpdate(pos, state.setValue(POWER, power));
                level.updateNeighborsAt(pos, state.getBlock());
                Direction back = state.getBlock() instanceof Wind ? Direction.DOWN : (state.getBlock() instanceof Clock ? state.getValue(FACING) : state.getValue(BlockStateProperties.HORIZONTAL_FACING)).getOpposite();
                level.updateNeighborsAt(pos.relative(back), state.getBlock());
            }
        }
        private static BlockEntity timerTarget(ServerLevel level, BlockPos pos, Direction facing)
        {
            BlockPos behind = pos.relative(facing.getOpposite());
            BlockEntity entity = level.getBlockEntity(behind);
            if (entity == null) entity = level.getBlockEntity(behind.relative(facing.getOpposite()));
            return entity;
        }
    }

    private static float wind(ServerLevel level, BlockPos pos)
    {
        CalendarDate date = CalendarSystem.now(level);
        return SurvivalWeather.wind(level, pos, date.ticks(), date.daysInMonth()).length();
    }
}

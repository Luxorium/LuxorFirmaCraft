/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.util.data.Fertilizer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class SoilFarmland extends BaseEntityBlock
{
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 15, 16);
    private static final TagKey<net.minecraft.world.level.material.Fluid> HYDRATING = TagKey.create(Registries.FLUID, LFC.id("hydrating"));
    private static final TagKey<Block> VERY_RICH = TagKey.create(Registries.BLOCK, LFC.id("very_rich_farmland"));
    private static final TagKey<Block> RICH = TagKey.create(Registries.BLOCK, LFC.id("rich_farmland"));
    private static final TagKey<Block> POOR = TagKey.create(Registries.BLOCK, LFC.id("poor_farmland"));
    private static final TagKey<Block> VERY_POOR = TagKey.create(Registries.BLOCK, LFC.id("very_poor_farmland"));
    private static final TagKey<Block> MORE = TagKey.create(Registries.BLOCK, LFC.id("increases_soil_hydration"));
    private static final TagKey<Block> LESS = TagKey.create(Registries.BLOCK, LFC.id("decreases_soil_hydration"));
    private static final TagKey<net.minecraft.world.item.Item> HOE = TagKey.create(Registries.ITEM, net.minecraft.resources.Identifier.fromNamespaceAndPath("c", "tools/hoe"));
    private final Block dirt;

    SoilFarmland(Properties properties, Block dirt) { super(properties); this.dirt = dirt; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new SoilFarmlandData(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual)
    { return level.isClientSide() ? null : createTickerHelper(actual, SoilFarmlandData.type, SoilFarmlandData::tick); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
    @Override protected boolean useShapeForLightOcclusion(BlockState state) { return true; }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        final BlockState above = level.getBlockState(pos.above());
        return !above.isSolid() || above.getBlock() instanceof FenceGateBlock || above.getBlock() instanceof MovingPistonBlock;
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    { return defaultBlockState().canSurvive(context.getLevel(), context.getClickedPos()) ? defaultBlockState() : dirt.defaultBlockState(); }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        if (direction == Direction.UP && !state.canSurvive(level, pos)) ticks.scheduleTick(pos, this, 1);
        return state;
    }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    { if (!state.canSurvive(level, pos)) level.setBlockAndUpdate(pos, Block.pushEntitiesUp(state, dirt.defaultBlockState(), level, pos)); }
    @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) { tick(state, level, pos, random); }

    public static int hydration(ServerLevel level, BlockPos pos)
    {
        if (fresh(level.getFluidState(pos.above()))) return 100;
        final var climate = Geology.climateAt(level, pos.getX(), pos.getZ());
        final float fraction = CalendarSystem.now(level).fractionOfYear() + 0.75f;
        final float rain = climate.rainfall() + climate.rainfallVariance() * climate.rainfall()
            * (Math.abs(4f * fraction + 1f - 4f * Mth.floor(fraction + 0.75f)) - 1f);
        final int rainHydration = Math.clamp((int) (rain / 10f), 0, 60);
        boolean nearWater = false;
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        search: for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) for (int y = -1; y <= 0; y++)
        {
            if (Math.max(Math.abs(x), Math.abs(z)) - 2 * y >= 5) continue;
            cursor.setWithOffset(pos, x, y, z);
            if (level.isLoaded(cursor) && fresh(level.getFluidState(cursor))) { nearWater = true; break search; }
        }
        final BlockState below = level.getBlockState(pos.below());
        final float multiplier = below.is(MORE) ? 2f : below.is(LESS) ? 0.5f : 1f;
        return Math.clamp((int) ((rainHydration + (nearWater ? 40 : 0)) * multiplier), 0, 100);
    }
    private static boolean fresh(FluidState state)
    {
        return state.is(HYDRATING);
    }

    static float fertilityBonus(BlockState state)
    {
        if (state.is(VERY_RICH)) return 1.2f;
        if (state.is(RICH)) return 1.1f;
        if (state.is(POOR)) return 0.9f;
        if (state.is(VERY_POOR)) return 0.8f;
        return 1f;
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (!(level.getBlockEntity(pos) instanceof SoilFarmlandData data)) return InteractionResult.PASS;
        final Fertilizer fertilizer = Fertilizer.get(stack);
        if (fertilizer != null)
        {
            final float[] amounts = {fertilizer.nitrogen(), fertilizer.phosphorus(), fertilizer.potassium()};
            final SoilFarmlandData.Nutrient[] nutrients = SoilFarmlandData.Nutrient.values();
            final float bonus = fertilityBonus(state);
            int next = Integer.MAX_VALUE;
            for (int i = 0; i < amounts.length; i++) if (amounts[i] > 0 && data.nutrient(nutrients[i]) < 1)
                next = Math.min(next, Mth.ceil((1 - data.nutrient(nutrients[i])) / (amounts[i] * bonus)));
            if (next == Integer.MAX_VALUE) return InteractionResult.PASS;
            final int count = player.isShiftKeyDown() ? (player.isCreative() ? Math.min(next, 99) : Math.min(next, stack.getCount())) : 1;
            if (level instanceof ServerLevel server)
            {
                Particles.nutrients(server, pos.above(), amounts[0], amounts[1], amounts[2]);
                data.fertilize(amounts[0], amounts[1], amounts[2], count * bonus);
                if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                    && data.nutrient(SoilFarmlandData.Nutrient.NITROGEN) == 1f
                    && data.nutrient(SoilFarmlandData.Nutrient.PHOSPHORUS) == 1f
                    && data.nutrient(SoilFarmlandData.Nutrient.POTASSIUM) == 1f)
                    StoneAdvancements.generic(serverPlayer, "full_fertilizer");
                stack.consume(count, player);
                TFCSounds.FERTILIZER_USE.play(level, pos);
            }
            return InteractionResult.SUCCESS;
        }
        if (stack.is(ItemTags.HOES) || stack.is(HOE))
        {
            if (level instanceof ServerLevel server) player.sendOverlayMessage(Component.translatable("tfc.tooltip.farmland.hydration_simple", hydration(server, pos)).append(" · ")
                .append(Component.translatable("tfc.tooltip.farmland.nutrients", String.format("%.2f", data.nutrient(SoilFarmlandData.Nutrient.NITROGEN) * 100), String.format("%.2f", data.nutrient(SoilFarmlandData.Nutrient.PHOSPHORUS) * 100), String.format("%.2f", data.nutrient(SoilFarmlandData.Nutrient.POTASSIUM) * 100))));
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }
}

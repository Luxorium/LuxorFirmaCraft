/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class Forge extends BaseEntityBlock
{
    static final IntegerProperty HEAT = IntegerProperty.create("heat_level", 0, 7);
    static final TagKey<Block> INSULATION = TagKey.create(Registries.BLOCK, LFC.id("charcoal_forge_insulation"));
    static final TagKey<Block> INVISIBLE = TagKey.create(Registries.BLOCK, LFC.id("charcoal_forge_invisible"));
    static BlockEntityType<ForgeData> TYPE;
    static void register()
    {
        LFC.item("raw_iron_bloom", net.minecraft.world.item.Item::new);
        LFC.item("refined_iron_bloom", net.minecraft.world.item.Item::new);
        LFC.item("mortar", net.minecraft.world.item.Item::new);
        LFC.block("fire_bricks", p -> new Block(p.mapColor(net.minecraft.world.level.material.MapColor.COLOR_RED).requiresCorrectToolForDrops().strength(2f, 6f)));
        LFC.block("reinforced_fire_bricks", p -> new Block(p.mapColor(net.minecraft.world.level.material.MapColor.COLOR_RED).requiresCorrectToolForDrops().strength(2f, 6f)));
        LFC.blockOnly("charcoal_pile", ForgePile::new);
        final Block forge = LFC.blockOnly("charcoal_forge", Forge::new);
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("charcoal_forge"), FabricBlockEntityTypeBuilder.create(ForgeData::new, forge).build());
        LFC.item("charcoal_forge_recovery", p -> new BlockItem(forge, p.overrideDescription("block.tfc.charcoal_forge")));
        ForgePile.registerBreakHandler();
        ForgeMenu.register();
        ForgeBloomery.register();
        ItemStorage.SIDED.registerForBlockEntity((data, face) -> face == null || TFCConfig.SERVER.charcoalForgeEnableAutomation.get()
            ? ContainerStorage.of(data, face) : net.fabricmc.fabric.api.transfer.v1.storage.Storage.empty(), TYPE);
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            final ItemStack item = player.getItemInHand(hand);
            if (!(level instanceof ServerLevel server) || !(item.is(Items.FLINT_AND_STEEL) || item.is(Items.FIRE_CHARGE))
                || !level.mayInteract(player, hit.getBlockPos()) || !level.getFluidState(hit.getBlockPos().relative(hit.getDirection())).isEmpty()
                || !player.mayUseItemAt(hit.getBlockPos().relative(hit.getDirection()), hit.getDirection(), item)) return InteractionResult.PASS;
            if (!ignite(server, hit.getBlockPos())) return InteractionResult.PASS;
            if (!player.isCreative()) { if (item.is(Items.FLINT_AND_STEEL)) item.hurtAndBreak(1, player, hand); else item.shrink(1); }
            return InteractionResult.SUCCESS;
        });
    }
    Forge(Properties p) { super(p.strength(0.2f).randomTicks().sound(TFCSounds.CHARCOAL).pushReaction(PushReaction.POPPED).lightLevel(state -> state.getValue(HEAT) * 2)); registerDefaultState(defaultBlockState().setValue(HEAT, 0)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(HEAT); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ForgeData(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type)
    { return level.isClientSide() ? null : createTickerHelper(type, TYPE, ForgeData::tick); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return box(0, 0, 0, 16, 14, 16); }
    @Override public void stepOn(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.Entity entity)
    {
        if (state.getValue(HEAT) > 0 && entity instanceof net.minecraft.world.entity.LivingEntity && level instanceof ServerLevel server)
            entity.hurtServer(server, entity.damageSources().hotFloor(), 1f);
        super.stepOn(level, pos, state, entity);
    }
    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (state.getValue(HEAT) == 0) return;
        if (valid(level, pos)) Firepit.spreadFire(level, pos.above(), random, 3);
        else level.setBlockAndUpdate(pos, state.setValue(HEAT, 0));
    }

    @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random)
    {
        if (state.getValue(HEAT) == 0) return;
        final double x = pos.getX() + .5, y = pos.getY() + .875, z = pos.getZ() + .5;
        if (random.nextInt(10) == 0) level.playLocalSound(x, y, z, net.minecraft.sounds.SoundEvents.FIRE_AMBIENT,
            net.minecraft.sounds.SoundSource.BLOCKS, .5f + random.nextFloat(), random.nextFloat() * .7f + .6f, false);
        for (int i = 0, n = 1 + random.nextInt(2); i < n; i++)
            level.addAlwaysVisibleParticle(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE,
                x + random.nextDouble() - random.nextDouble(), y + random.nextDouble(), z + random.nextDouble() - random.nextDouble(), 0, .07, 0);
        if (random.nextInt(8) == 1) level.addParticle(net.minecraft.core.particles.ParticleTypes.LAVA, x, y, z, 0, .005, 0);
    }
    static boolean valid(LevelReader level, BlockPos pos)
    {
        final BlockState above = level.getBlockState(pos.above());
        if (!above.isAir() && !above.is(INVISIBLE)) return false;
        for (Direction direction : new Direction[] {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST})
            if (!level.getBlockState(pos.relative(direction)).is(INSULATION)) return false;
        final BlockPos chimney = pos.above();
        if (level.canSeeSky(chimney)) return true;
        for (Direction direction : Direction.Plane.HORIZONTAL)
            for (int distance = 1; distance <= 2; distance++) if (level.canSeeSky(chimney.relative(direction, distance))) return true;
        return false;
    }
    static boolean ignite(ServerLevel level, BlockPos pos)
    {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ForgeBloomery) return ForgeBloomery.ignite(level, pos);
        if (state.getBlock() instanceof ForgePile && state.getValue(ForgePile.LAYERS) >= 7 && valid(level, pos))
        {
            if (!level.setBlock(pos, LFC.block("charcoal_forge").defaultBlockState().setValue(HEAT, 2), UPDATE_ALL)) return false;
            if (level.getBlockEntity(pos) instanceof ForgeData data) { data.initialize(level); return true; }
            return false;
        }
        if (BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(LFC.id("crucible"))) { pos = pos.below(); state = level.getBlockState(pos); }
        return state.getBlock() instanceof Forge && valid(level, pos) && level.getBlockEntity(pos) instanceof ForgeData data && data.light(level);
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
        Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    { return state.getValue(HEAT) > 0 && !valid(level, pos) ? state.setValue(HEAT, 0) : state; }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (stack.is(LFC.item("firestarter")) || stack.is(LFC.item("flint_and_pyrite")) || stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof ForgeData data)
        {
            if (!data.insertHand(stack, player)) ForgeMenu.open(server, data);
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    { if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof ForgeData data) ForgeMenu.open(server, data); return InteractionResult.SUCCESS; }
}

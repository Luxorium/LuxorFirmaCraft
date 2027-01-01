/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.core.BlockPos;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import net.dries007.tfc.fabric.util.data.Fuel;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

class Firepit extends BaseEntityBlock
{
    static final IntegerProperty LOGS = IntegerProperty.create("logs", 0, 4);
    static final IntegerProperty SMOKE_LEVEL = IntegerProperty.create("smoke_level", 0, 4);
    // Ordered encodings of the attainable four-log burn-stage combinations.
    static final int[] LOG_STAGE_CODES = {0, 1, 5, 21, 22, 26, 27, 64, 80, 84, 85, 86, 90, 91, 106, 107,
        148, 149, 164, 165, 169, 170, 171, 175, 191, 228, 229, 233, 234, 250, 254, 255, 256};
    static final IntegerProperty LOG_STAGE = IntegerProperty.create("log_stage", 0, LOG_STAGE_CODES.length - 1);
    static final TagKey<Item> STICKS = TagKey.create(Registries.ITEM, LFC.id("firepit_sticks"));
    static final TagKey<Item> KINDLING = TagKey.create(Registries.ITEM, LFC.id("firepit_kindling"));
    static final TagKey<Item> FUEL = TagKey.create(Registries.ITEM, LFC.id("firepit_fuel"));
    static final TagKey<Item> INITIAL = TagKey.create(Registries.ITEM, LFC.id("firepit_logs"));
    static final TagKey<Item> FIRESTART_DURABILITY = TagKey.create(Registries.ITEM, LFC.id("starts_fires_with_durability"));
    static final TagKey<Item> FIRESTART_ITEMS = TagKey.create(Registries.ITEM, LFC.id("starts_fires_with_items"));
    private static final VoxelShape SHAPE = Shapes.or(box(0, 0, 0, 16, 2, 16), box(2, 2, 2, 14, 6, 14));
    static BlockEntityType<FirepitData> type;

    static void register()
    {
        Torches.register();
        for (String path : List.of("powder/wood_ash", "powder/lime", "powder/soda_ash", "cactus_wood", "dried_cactus_wood", "stick_bundle", "stick_bunch")) LFC.item(path, Item::new);
        LogPiles.register();
        Firebox.register();
        BlastFurnace.register();
        final Block pit = LFC.block("firepit", Firepit::new);
        final Block stove = LFC.block("stove", FirepitStove::new);
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("firepit"),
            FabricBlockEntityTypeBuilder.create(FirepitData::new, pit, stove).build());
        FirepitGrill.register();
        FirepitPot.register();
        ItemStorage.SIDED.registerForBlockEntity(FirepitAutomation::forSide, type);
        FirepitMenu.register();
        FirepitHeatingRecipe.register();
        Bellows.register();
        HeatConfig.register();
        FiremakingConfig.register();
        FireJackLantern.register();
        LFC.item("flint_and_pyrite", FlintAndPyrite::new);
        Pottery.registerFirepit(Firepit::light);
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            final ItemStack stack = player.getItemInHand(hand);
            if (!(level instanceof ServerLevel server) || player.isSpectator()) return InteractionResult.PASS;
            final boolean durable = stack.is(Items.FLINT_AND_STEEL) || stack.is(FIRESTART_DURABILITY);
            final boolean consumed = stack.is(Items.FIRE_CHARGE) || stack.is(FIRESTART_ITEMS);
            if (!durable && !consumed) return InteractionResult.PASS;
            final BlockPos clicked = hit.getBlockPos(), target = clicked.relative(hit.getDirection());
            if (!level.mayInteract(player, clicked) || !level.mayInteract(player, target)
                || !player.mayUseItemAt(target, hit.getDirection(), stack)) return InteractionResult.PASS;
            final var action = FiremakingTargets.attempt(server, clicked, hit.getDirection(), player, stack, true, 1f);
            if (action == TFCEvents.Action.DENY) return InteractionResult.FAIL;
            if (action == TFCEvents.Action.PASS) return InteractionResult.PASS;
            if (stack.is(Items.FLINT_AND_STEEL)) level.playSound(null, clicked, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1f, .8f + level.getRandom().nextFloat() * .4f);
            else if (stack.is(Items.FIRE_CHARGE)) level.playSound(null, clicked, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1f, 1f);
            if (!player.isCreative())
            {
                if (durable) stack.hurtAndBreak(1, player, hand);
                else stack.shrink(1);
            }
            return InteractionResult.SUCCESS;
        });
    }

    private final boolean stove;

    Firepit(Properties p) { this(p, false); }

    Firepit(Properties p, boolean stove)
    {
        super(p.strength(stove ? 3f : 0.4f).randomTicks().noOcclusion()
            .sound(stove ? BlockSoundSets.METAL : BlockSoundSets.NETHER_WART)
            .lightLevel(state -> state.getValue(LIT) ? 15 : 0));
        this.stove = stove;
        registerDefaultState(defaultBlockState().setValue(LIT, false).setValue(HORIZONTAL_AXIS, Direction.Axis.X).setValue(LOGS, 0).setValue(SMOKE_LEVEL, 0).setValue(LOG_STAGE, LOG_STAGE_CODES.length - 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(LIT, HORIZONTAL_AXIS, LOGS, SMOKE_LEVEL, LOG_STAGE); }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        return defaultBlockState().setValue(HORIZONTAL_AXIS, context.getHorizontalDirection().getAxis());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new FirepitData(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual)
    {
        return level.isClientSide() ? null : createTickerHelper(actual, type, FirepitData::tick);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        final BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
        Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        return direction == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (state.getValue(LIT) && !stove)
            spreadFire(level, pos, random, 2);
    }

    static void spreadFire(ServerLevel level, BlockPos pos, RandomSource random, int radius)
    {
        if (!level.canSpreadFireAround(pos)) return;
        for (int i = 0; i < radius; i++)
        {
            pos = pos.relative(Direction.Plane.HORIZONTAL.getRandomDirection(random));
            if (level.getRandom().nextFloat() < 0.25f) pos = pos.above();
            if (!level.isEmptyBlock(pos)) return;
            for (Direction face : Direction.values())
            {
                final BlockState neighbor = level.getBlockState(pos.relative(face));
                final var fuel = FlammableBlockRegistry.getDefaultInstance().get(neighbor.getBlock());
                if (fuel != null && fuel.getBurnOdds() > 0 && neighbor.getFluidState().isEmpty())
                {
                    level.setBlockAndUpdate(pos, Blocks.FIRE.defaultBlockState());
                    return;
                }
            }
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random)
    {
        if (!state.getValue(LIT)) return;
        final double x = pos.getX() + 0.5, y = pos.getY() + 0.5, z = pos.getZ() + 0.5;
        final int smoke = state.getValue(SMOKE_LEVEL);
        if (random.nextInt(10) == 0)
            level.playLocalSound(x, y, z, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 0.5f + random.nextFloat(), random.nextFloat() * 0.7f + 0.6f, false);
        for (int i = 0, count = random.nextInt(4 + smoke); i < count; i++)
            level.addParticle(ParticleTypes.SMOKE, x + (random.nextDouble() - random.nextDouble()) * 0.5, y + random.nextDouble(),
                z + (random.nextDouble() - random.nextDouble()) * 0.5, 0, 0.005, 0);
        if (random.nextInt(6 - smoke) == 1)
            level.addParticle(ParticleTypes.LARGE_SMOKE, x + (random.nextDouble() - random.nextDouble()) * 0.5, y + random.nextDouble(),
                z + (random.nextDouble() - random.nextDouble()) * 0.5, 0, 0.005, 0);
        if (random.nextInt(4) == 0 && level.getBlockEntity(pos) instanceof FirepitData pit)
            for (int i = 0; i < pit.ash(); i++)
                level.addParticle(new DustParticleOptions(0xe0cf94, 1f), x + (random.nextDouble() - random.nextDouble()) * 0.5,
                    pos.getY() + 0.25, z + (random.nextDouble() - random.nextDouble()) * 0.5, 0, 0, 0);
        if (random.nextInt(9 - smoke) == 0)
            for (int i = 0, count = 1 + random.nextInt(3); i < count; i++)
                level.addAlwaysVisibleParticle(Particles.SMOKES.get(smoke), x + (random.nextDouble() - random.nextDouble()) * 0.5,
                    y + random.nextDouble(), z + (random.nextDouble() - random.nextDouble()) * 0.5, 0, 0.07, 0);
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity)
    {
        if (state.getValue(LIT) && entity instanceof LivingEntity && level instanceof ServerLevel server)
            entity.hurtServer(server, entity.damageSources().hotFloor(), 1f);
        super.stepOn(level, pos, state, entity);
    }

    Block attachment(ItemStack stack)
    {
        if (this instanceof FirepitPot || this instanceof FirepitGrill) return null;
        if (stack.is(LFC.item("ceramic/pot"))) return LFC.block(stove ? "stove_pot" : "pot");
        return !stove && stack.is(LFC.item("wrought_iron_grill")) ? LFC.block("grill") : null;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        final Block target = attachment(stack);
        if (target != null)
        {
            if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof FirepitData pit && pit.convert(server, target))
            {
                if (!player.isCreative()) stack.shrink(1);
                if (player instanceof ServerPlayer serverPlayer) StoneAdvancements.firepitCreated(serverPlayer, level.getBlockState(pos));
            }
            return InteractionResult.SUCCESS;
        }
        if (stove && stack.is(LFC.item("wrought_iron_grill"))) return InteractionResult.FAIL;
        if (stack.is(LFC.item("firestarter")) || stack.is(LFC.item("flint_and_pyrite"))) return InteractionResult.PASS;
        if (stack.is(FUEL) && Fuel.get(stack) != null && level.getBlockEntity(pos) instanceof FirepitData pit)
        {
            if (level instanceof ServerLevel && pit.addFuel(stack, player)) return InteractionResult.SUCCESS;
            if (level.isClientSide()) return InteractionResult.SUCCESS;
        }
        if (stack.is(Items.FLINT_AND_STEEL))
        {
            if (level instanceof ServerLevel server && server.mayInteract(player, pos) && server.getBlockEntity(pos) instanceof FirepitData pit && !state.getValue(LIT) && pit.light(server) && !player.isCreative())
                stack.hurtAndBreak(1, player, hand);
            return InteractionResult.SUCCESS;
        }
        if (stack.is(Items.FIRE_CHARGE))
        {
            if (level instanceof ServerLevel server && server.mayInteract(player, pos) && server.getBlockEntity(pos) instanceof FirepitData pit && !state.getValue(LIT) && pit.light(server)
                && !player.isCreative()) stack.shrink(1);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof FirepitData pit)
        {
            if (!state.getValue(LIT) && pit.ash() > 0)
            {
                ItemStack ash = new ItemStack(LFC.item("powder/wood_ash"), pit.takeAsh());
                if (!player.getInventory().add(ash)) player.drop(ash, false, net.minecraft.util.Prediction.SERVER_ONLY);
            }
            else FirepitMenu.open(server, pit);
        }
        return InteractionResult.SUCCESS;
    }

    // Upstream treats a failed firepit chance as a handled failure, preventing
    // the generic fire fallback while keeping all the dropped ingredients.
    static Pottery.FirepitResult light(ServerLevel level, BlockPos pos, Player player, float baseChance)
    {
        if (level.getBlockEntity(pos) instanceof FirepitData pit)
            return pit.light(level) ? Pottery.FirepitResult.SUCCESS : Pottery.FirepitResult.PASS;
        if (!level.isEmptyBlock(pos)) return Pottery.FirepitResult.PASS;
        final BlockState state = LFC.block("firepit").defaultBlockState().setValue(HORIZONTAL_AXIS, player == null ? Direction.Axis.X : player.getDirection().getAxis());
        if (!state.canSurvive(level, pos)) return Pottery.FirepitResult.PASS;
        final List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(0.5, 0, 0.5), ItemEntity::isAlive);
        final List<ItemEntity> usable = new ArrayList<>();
        final List<ItemStack> initialLogs = new ArrayList<>();
        int sticks = 0, kindling = 0;
        for (ItemEntity entity : items)
        {
            final ItemStack stack = entity.getItem();
            if (stack.is(STICKS)) { usable.add(entity); sticks += stack.getCount(); }
            else if (stack.is(KINDLING)) { usable.add(entity); kindling += stack.getCount(); }
            else if (initialLogs.size() < 4 && stack.is(INITIAL))
            {
                usable.add(entity);
                for (int i = 0; i < stack.getCount() && initialLogs.size() < 4; i++)
                    initialLogs.add(stack.getItem().getDefaultInstance());
            }
        }
        if (sticks < 3 || initialLogs.isEmpty()) return Pottery.FirepitResult.PASS;
        final float chance = baseChance + Math.min(0.5f, kindling * 0.1f);
        if (level.getRandom().nextFloat() >= chance) return Pottery.FirepitResult.FAILED;
        if (!level.setBlock(pos, state, UPDATE_ALL) || !(level.getBlockEntity(pos) instanceof FirepitData pit)) return Pottery.FirepitResult.FAILED;
        usable.forEach(ItemEntity::discard);
        for (int i = 0; i < initialLogs.size(); i++) pit.inventory.setItem(i, initialLogs.get(i));
        pit.light(level);
        if (player instanceof ServerPlayer serverPlayer) StoneAdvancements.firepitCreated(serverPlayer, level.getBlockState(pos));
        return Pottery.FirepitResult.SUCCESS;
    }

    static void consume(List<ItemEntity> drops, int count)
    {
        for (ItemEntity drop : drops)
        {
            if (count <= 0) break;
            final ItemStack remaining = drop.getItem().copy();
            final int taken = Math.min(count, remaining.getCount());
            remaining.shrink(taken);
            count -= taken;
            if (remaining.isEmpty()) drop.discard();
            else drop.setItem(remaining);
        }
    }

    static void igniteSound(Level level, BlockPos pos)
    {
        level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1, 1);
    }
}

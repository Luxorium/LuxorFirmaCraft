/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorageUtil;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

class FirepitPot extends Firepit
{
    static BlockEntityType<FirepitPotData> type;
    static void register()
    {
        Block pot = LFC.block("pot", FirepitPot::new);
        Block stove = LFC.block("stove_pot", FirepitStovePot::new);
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("pot"), FabricBlockEntityTypeBuilder.create(FirepitPotData::new, pot, stove).build());
        ItemStorage.SIDED.registerForBlockEntity(FirepitAutomation::forSide, type);
        FluidStorage.SIDED.registerForBlockEntity(FirepitPotData::fluidStorage, type);
        FirepitPotRecipes.register(); FirepitPotMenu.register();
        FoodProperties edible = new FoodProperties(0, 0, false);
        for (String nutrient : new String[]{"grain", "fruit", "vegetables", "protein", "dairy"})
            LFC.item("food/" + nutrient + "_soup", p -> new FirepitSoupItem(p.food(edible).component(SurvivalFood.TYPE, SurvivalFood.UNDATED)));
    }
    FirepitPot(Properties p) { this(p, false); }
    FirepitPot(Properties p, boolean stove) { super(p, stove); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new FirepitPotData(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual)
    { return level.isClientSide() ? null : createTickerHelper(actual, type, (world, pos, block, data) -> {
        FirepitData.tick(world, pos, block, data);
        if (world instanceof ServerLevel server) data.flushClientSync(server);
    }); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Shapes.or(Block.box(0, 0, 0, 16, 2, 16), Block.box(2, 0, 2, 14, 14, 14)); }
    private static final net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> POT_DAMAGE = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE, LFC.id("pot"));
    @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random)
    {
        super.animateTick(state, level, pos, random);
        if (!(level.getBlockEntity(pos) instanceof FirepitPotData pot) || !pot.visualBoiling()) return;
        double y = pos.getY() + .625 + (this instanceof FirepitStovePot ? .4375 : 0);
        for (int i = 0, count = 4 + random.nextInt(5); i < count; i++)
            level.addParticle(Particles.BUBBLE, pos.getX() + .5 + (random.nextFloat() - .5) * .375,
                y, pos.getZ() + .5 + (random.nextFloat() - .5) * .375, 0, .05, 0);
        level.addParticle(Particles.STEAM, pos.getX() + .5, y + .175, pos.getZ() + .5, Particles.triangle(random), .5, Particles.triangle(random));
        level.playLocalSound(pos.getX() + .5, y, pos.getZ() + .5, SoundEvents.WATER_AMBIENT, SoundSource.BLOCKS, 1f, .4f + random.nextFloat() * .7f, false);
    }
    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (!(level.getBlockEntity(pos) instanceof FirepitPotData pot)) return InteractionResult.PASS;
        if (held.is(LFC.item("firestarter")) || held.is(LFC.item("flint_and_pyrite")) || held.is(Items.FLINT_AND_STEEL) || held.is(Items.FIRE_CHARGE))
            return super.useItemOn(held, state, level, pos, player, hand, hit);
        if (level instanceof ServerLevel && pot.serve(player, held)) return InteractionResult.SUCCESS;
        if (level instanceof ServerLevel && !pot.cooking() && FluidStorageUtil.interactWithFluidStorage(pot.fluidStorage(null), player, hand)) return InteractionResult.SUCCESS;
        if (held.is(FUEL) && hit.getLocation().y - pos.getY() < .6)
        {
            if (level instanceof ServerLevel && pot.addFuel(held, player)) return InteractionResult.SUCCESS;
            if (level.isClientSide()) return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer server) FirepitPotMenu.open(server, pot);
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        if (!(level.getBlockEntity(pos) instanceof FirepitPotData pot)) return InteractionResult.PASS;
        if (player.isShiftKeyDown() && !pot.cooking())
        {
            if (level instanceof ServerLevel server)
            {
                if (!state.getValue(LIT) && pot.ash() > 0)
                {
                    ItemStack ash = new ItemStack(LFC.item("powder/wood_ash"), pot.takeAsh());
                    if (!player.getInventory().add(ash)) player.drop(ash, false, net.minecraft.util.Prediction.SERVER_ONLY);
                    return InteractionResult.SUCCESS;
                }
                if (!pot.canRemovePot()) { if (player instanceof ServerPlayer viewer) FirepitPotMenu.open(viewer, pot); return InteractionResult.SUCCESS; }
                Block target = LFC.block(this instanceof FirepitStovePot ? "stove" : "firepit");
                if (pot.convert(server, target))
                {
                    ItemStack ceramic = new ItemStack(LFC.item("ceramic/pot"));
                    if (!player.getInventory().add(ceramic)) player.drop(ceramic, false, net.minecraft.util.Prediction.SERVER_ONLY);
                    if (state.getValue(LIT)) { player.hurtServer(server, server.damageSources().source(POT_DAMAGE), 1f); FirepitData.hot(server, pos); }
                }
            }
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer server) FirepitPotMenu.open(server, pot);
        return InteractionResult.SUCCESS;
    }
}

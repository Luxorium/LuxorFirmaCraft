/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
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

final class FirepitGrill extends Firepit
{
    static BlockEntityType<FirepitGrillData> type;
    static void register()
    {
        LFC.item("wrought_iron_grill", Item::new);
        Block block = LFC.block("grill", FirepitGrill::new);
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("grill"), FabricBlockEntityTypeBuilder.create(FirepitGrillData::new, block).build());
        ItemStorage.SIDED.registerForBlockEntity(FirepitAutomation::forSide, type);
        FirepitGrillMenu.register();
    }
    FirepitGrill(Properties properties) { super(properties); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new FirepitGrillData(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual)
    { return level.isClientSide() ? null : createTickerHelper(actual, type, (world, pos, block, data) -> {
        FirepitData.tick(world, pos, block, data);
        if (world instanceof ServerLevel server) data.flushClientSync(server);
    }); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Shapes.or(Block.box(0, 0, 0, 16, 2, 16), Block.box(2, 0, 2, 14, 11, 14)); }
    private static int selected(BlockHitResult hit, BlockPos pos)
    {
        double x = hit.getLocation().x - pos.getX(), y = hit.getLocation().y - pos.getY(), z = hit.getLocation().z - pos.getZ();
        if (y < .59 || y > .71) return -1;
        if (x >= .4 && x <= .6 && z >= .4 && z <= .6) return 8;
        if (x >= .2 && x <= .4 && z >= .2 && z <= .4) return 4;
        if (x >= .2 && x <= .4 && z >= .6 && z <= .8) return 5;
        if (x >= .6 && x <= .8 && z >= .2 && z <= .4) return 6;
        if (x >= .6 && x <= .8 && z >= .6 && z <= .8) return 7;
        return -1;
    }
    private static final VoxelShape[] SLOT_SHAPES = {
        Shapes.box(.2, .65, .2, .4, .7, .4), Shapes.box(.2, .6, .6, .4, .7, .8),
        Shapes.box(.6, .6, .2, .8, .7, .4), Shapes.box(.6, .6, .6, .8, .7, .8),
        Shapes.box(.4, .65, .4, .6, .7, .6)
    };
    static VoxelShape selectionShape(BlockHitResult hit, BlockPos pos)
    {
        final int slot = selected(hit, pos);
        return slot < 4 || slot > 8 ? null : SLOT_SHAPES[slot - 4];
    }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (stack.is(LFC.item("firestarter")) || stack.is(LFC.item("flint_and_pyrite")) || stack.is(net.minecraft.world.item.Items.FLINT_AND_STEEL)
            || stack.is(net.minecraft.world.item.Items.FIRE_CHARGE)) return super.useItemOn(stack, state, level, pos, player, hand, hit);
        if (stack.is(FUEL) && hit.getLocation().y - pos.getY() < .6 && level.getBlockEntity(pos) instanceof FirepitGrillData grill)
        {
            if (level instanceof ServerLevel && grill.addFuel(stack, player)) return InteractionResult.SUCCESS;
            if (level.isClientSide()) return InteractionResult.SUCCESS;
        }
        int slot = selected(hit, pos);
        if (slot >= 0 && level.getBlockEntity(pos) instanceof FirepitGrillData grill && !grill.reserved(slot)
            && grill.inventory.getItem(slot).isEmpty() && (level.isClientSide() || level instanceof ServerLevel server && FirepitGrillData.accepts(server, stack)))
        {
            if (!level.isClientSide()) { grill.inventory.setItem(slot, stack.copyWithCount(1)); if (!player.isCreative()) stack.shrink(1); }
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof FirepitGrillData grill) FirepitGrillMenu.open(server, grill);
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        if (!(level.getBlockEntity(pos) instanceof FirepitGrillData grill)) return InteractionResult.PASS;
        int slot = selected(hit, pos);
        if (player.isShiftKeyDown() && slot >= 0 && !grill.reserved(slot) && !grill.inventory.getItem(slot).isEmpty())
        {
            if (!level.isClientSide())
            {
                ItemStack result = grill.inventory.removeItemNoUpdate(slot); grill.inventory.setChanged();
                if (!player.getInventory().add(result)) player.drop(result, false, net.minecraft.util.Prediction.SERVER_ONLY);
            }
            return InteractionResult.SUCCESS;
        }
        if (player.isShiftKeyDown())
        {
            if (level instanceof ServerLevel && !state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT) && grill.ash() > 0)
            {
                ItemStack ash = new ItemStack(LFC.item("powder/wood_ash"), grill.takeAsh());
                if (!player.getInventory().add(ash)) player.drop(ash, false, net.minecraft.util.Prediction.SERVER_ONLY);
                return InteractionResult.SUCCESS;
            }
            if (level instanceof ServerLevel server && grill.convert(server, LFC.block("firepit")))
            {
                ItemStack part = new ItemStack(LFC.item("wrought_iron_grill"));
                if (!player.getInventory().add(part)) player.drop(part, false, net.minecraft.util.Prediction.SERVER_ONLY);
                if (state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)) player.hurtServer(server, server.damageSources().source(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE, LFC.id("grill"))), 1f);
                if (state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)) FirepitData.hot(server, pos);
            }
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer server) FirepitGrillMenu.open(server, grill);
        return InteractionResult.SUCCESS;
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class AnvilBlock extends BaseEntityBlock
{
    static final String[] ROCKS = {"andesite", "basalt", "dacite", "diorite", "gabbro", "granite", "rhyolite"};
    static final String[] METALS = {"copper", "bronze", "bismuth_bronze", "black_bronze", "wrought_iron", "steel", "black_steel", "blue_steel", "red_steel"};
    static final TagKey<Item> HAMMER = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/hammer"));
    static final TagKey<Item> CHISEL = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/chisel"));
    static final TagKey<Item> FLUX = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("tfc", "welding_flux"));
    static BlockEntityType<AnvilData> TYPE;
    static SoundEvent HIT;
    final int tier;
    final boolean rock;

    static void register()
    {
        Identifier sound = Identifier.fromNamespaceAndPath("tfc", "block.anvil.hit");
        HIT = Registry.register(BuiltInRegistries.SOUND_EVENT, sound, SoundEvent.createVariableRangeEvent(sound));
        AnvilWorking.register();
        AnvilRecipe.register();
        WeldingRecipe.register();
        List<Block> blocks = new ArrayList<>();
        for (String name : ROCKS) blocks.add(LFC.block("rock/anvil/" + name, p -> new AnvilBlock(p, 0, true)));
        for (String name : METALS) blocks.add(LFC.block("metal/anvil/" + name, p -> new AnvilBlock(p, tier(name), false)));
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("anvil"),
            FabricBlockEntityTypeBuilder.create(AnvilData::new, blocks.toArray(Block[]::new)).build());
        net.fabricmc.fabric.api.transfer.v1.item.ItemStorage.SIDED.registerForBlockEntity(AnvilData::itemStorage, TYPE);
        AnvilMenu.register();
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            ItemStack tool = player.getItemInHand(hand);
            if (!(level instanceof ServerLevel server) || !tool.is(HAMMER) || hit.getDirection() != Direction.UP
                || !level.getBlockState(hit.getBlockPos().above()).isAir() || player.isSpectator()) return InteractionResult.PASS;
            InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            if (player.getItemInHand(other).is(CHISEL) || !server.mayInteract(player, hit.getBlockPos())) return InteractionResult.PASS;
            Identifier id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(hit.getBlockPos()).getBlock());
            if (!id.getNamespace().equals("tfc") || !id.getPath().startsWith("rock/raw/")) return InteractionResult.PASS;
            String name = id.getPath().substring("rock/raw/".length());
            for (String rock : ROCKS)
            {
                if (rock.equals(name))
                {
                    if (!server.setBlockAndUpdate(hit.getBlockPos(), LFC.block("rock/anvil/" + rock).defaultBlockState())) return InteractionResult.FAIL;
                    if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)
                        StoneAdvancements.rockAnvil(serverPlayer, server.getBlockState(hit.getBlockPos()));
                    return InteractionResult.SUCCESS;
                }
            }
            return InteractionResult.PASS;
        });
    }

    private static int tier(String name)
    {
        return switch (name) {
            case "copper" -> 1;
            case "bronze", "bismuth_bronze", "black_bronze" -> 2;
            case "wrought_iron" -> 3;
            case "steel" -> 4;
            case "black_steel" -> 5;
            default -> 6;
        };
    }

    AnvilBlock(Properties properties, int tier, boolean rock)
    {
        super((rock ? properties : properties.noOcclusion()).strength(rock ? 2 : 10, 10).requiresCorrectToolForDrops()
            .sound(rock ? BlockSoundSets.STONE : BlockSoundSets.ANVIL));
        this.tier = tier;
        this.rock = rock;
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(BlockStateProperties.HORIZONTAL_FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection().getClockWise()); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new AnvilData(pos, state); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        if (rock) return box(0, 0, 0, 16, 14, 16);
        return state.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis() == Direction.Axis.X
            ? box(0, 0, 3, 16, 11, 13) : box(3, 0, 0, 13, 11, 16);
    }
    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        return interact(held, level, pos, player, hand);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        return interact(player.getMainHandItem(), level, pos, player, InteractionHand.MAIN_HAND);
    }
    private InteractionResult interact(ItemStack held, Level level, BlockPos pos, Player player, InteractionHand hand)
    {
        if (!(level.getBlockEntity(pos) instanceof AnvilData anvil)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer server)) return InteractionResult.PASS;
        if (!player.isShiftKeyDown()) { AnvilMenu.open(server, anvil); return InteractionResult.SUCCESS; }
        if (held.isEmpty())
        {
            for (int slot : new int[]{0, 1})
                if (!anvil.inventory.getItem(slot).isEmpty() && !anvil.reserved(slot))
                {
                    ItemStack extracted = anvil.inventory.removeItem(slot, 1);
                    if (slot == 0) AnvilWorking.clearIfUnworked(extracted);
                    player.setItemInHand(hand, extracted);
                    return InteractionResult.SUCCESS;
                }
        }
        else if (held.is(HAMMER)) return anvil.weld(server, true) == InteractionResult.PASS ? InteractionResult.PASS : InteractionResult.SUCCESS;
        else if (anvil.insertHeld(player, hand)) return InteractionResult.SUCCESS;
        return InteractionResult.PASS;
    }
}

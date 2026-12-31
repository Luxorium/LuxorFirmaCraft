/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class PotteryQuern extends BaseEntityBlock
{
    private static final VoxelShape BASE = box(0, 0, 0, 16, 10, 16);
    private static final BooleanProperty HAS_HANDSTONE = BooleanProperty.create("has_handstone");
    private static final VoxelShape LOADED = Shapes.or(BASE, box(3, 10, 3, 13, 13.76, 13));
    private static final int MANUAL_TICKS = 90;
    private static BlockEntityType<QuernEntity> type;
    private static Item handstone;

    static void register()
    {
        handstone = LFC.item("handstone", props -> new Item(props.durability(250)));
        final Block quern = LFC.block("quern", PotteryQuern::new);
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("quern"),
            FabricBlockEntityTypeBuilder.create(QuernEntity::new, quern).build());
    }

    private PotteryQuern(Properties properties)
    {
        super(properties.strength(2f, 6f).sound(BlockSoundSets.STONE).noOcclusion().pushReaction(PushReaction.IMMOVEABLE));
        registerDefaultState(defaultBlockState().setValue(HAS_HANDSTONE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(HAS_HANDSTONE);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        return state.getValue(HAS_HANDSTONE) ? LOADED : BASE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state)
    {
        return new QuernEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual)
    {
        return level.isClientSide() ? null : createTickerHelper(actual, type, QuernEntity::tick);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (stack.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!stack.is(handstone) && !Pottery.canGrind(stack)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && !Survival.isRotten(server, stack) && level.getBlockEntity(pos) instanceof QuernEntity quern)
        {
            quern.insert(player, stack);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof QuernEntity quern)
        {
            quern.operate(server, player);
        }
        return InteractionResult.SUCCESS;
    }

    private static final class QuernEntity extends BlockEntity
    {
        private static final int STONE = 0, INPUT = 1, OUTPUT = 2;
        private final NonNullList<ItemStack> slots = NonNullList.withSize(3, ItemStack.EMPTY);
        private int remaining;

        private QuernEntity(BlockPos pos, BlockState state)
        {
            super(type, pos, state);
        }

        private void insert(Player player, ItemStack stack)
        {
            if (remaining > 0) return;
            final int slot = stack.is(handstone) ? STONE : INPUT;
            if (slot == INPUT && slots.get(STONE).isEmpty())
            {
                player.sendOverlayMessage(Component.literal("Fit a handstone first"));
                return;
            }
            if (!slots.get(slot).isEmpty() || !slots.get(OUTPUT).isEmpty()) return;
            slots.set(slot, stack.consumeAndReturn(1, player));
            if (slot == STONE) updateStone();
            setChanged();
            player.sendOverlayMessage(Component.literal(slot == STONE ? "Handstone fitted" : "Use an empty hand to grind"));
        }

        private void operate(ServerLevel server, Player player)
        {
            if (remaining > 0) return;
            if (!slots.get(OUTPUT).isEmpty())
            {
                take(player, OUTPUT);
            }
            else if (player.isShiftKeyDown())
            {
                take(player, INPUT);
                take(player, STONE);
            }
            else if (!slots.get(STONE).isEmpty() && !slots.get(INPUT).isEmpty())
            {
                remaining = MANUAL_TICKS;
                server.playSound(null, worldPosition, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 1f, 0.75f);
                setChanged();
            }
            else
            {
                player.sendOverlayMessage(Component.literal(slots.get(STONE).isEmpty() ? "Fit a handstone first" : "Add an ingredient or sneak-use to remove the handstone"));
            }
        }

        private void take(Player player, int slot)
        {
            if (slots.get(slot).isEmpty()) return;
            player.getInventory().placeItemBackInInventory(ContainerHelper.takeItem(slots, slot), Prediction.SERVER_ONLY);
            if (slot == STONE) updateStone();
            setChanged();
        }

        private void updateStone()
        {
            if (level != null) level.setBlockAndUpdate(worldPosition, getBlockState().setValue(HAS_HANDSTONE, !slots.get(STONE).isEmpty()));
        }

        private static void tick(Level level, BlockPos pos, BlockState state, QuernEntity quern)
        {
            if (quern.remaining <= 0 || !(level instanceof ServerLevel server)) return;
            final ItemStack input = quern.slots.get(INPUT);
            final ItemStack stone = quern.slots.get(STONE);
            if (quern.remaining % 3 == 0 && !input.isEmpty())
            {
                server.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, input.getItem()),
                    pos.getX() + 0.5, pos.getY() + 0.81, pos.getZ() + 0.5, 2, 0.2, 0.04, 0.2, 0.04);
            }
            quern.remaining--;
            quern.setChanged();
            if (quern.remaining > 0 || input.isEmpty() || !stone.is(handstone) || !quern.slots.get(OUTPUT).isEmpty()) return;
            final ItemStack result = Pottery.grind(server, input);
            if (result.isEmpty()) return;
            quern.slots.set(OUTPUT, result);
            input.shrink(1);
            stone.hurtAndBreak(1, server, null, broken -> server.playSound(null, pos, SoundEvents.ITEM_BREAK, SoundSource.BLOCKS, 1f, 1f));
            if (stone.isEmpty()) quern.updateStone();
            server.playSound(null, pos, SoundEvents.ARMOR_STAND_FALL, SoundSource.BLOCKS, 0.8f, 1f);
        }

        @Override
        protected void saveAdditional(ValueOutput output)
        {
            super.saveAdditional(output);
            ContainerHelper.saveAllItems(output, slots);
            output.putInt("recipeTimer", remaining);
        }

        @Override
        protected void loadAdditional(ValueInput input)
        {
            super.loadAdditional(input);
            slots.clear();
            ContainerHelper.loadAllItems(input, slots);
            remaining = Math.clamp(input.getIntOr("recipeTimer", 0), 0, MANUAL_TICKS);
        }

        @Override
        public void preRemoveSideEffects(BlockPos pos, BlockState state)
        {
            super.preRemoveSideEffects(pos, state);
            if (level instanceof ServerLevel server)
            {
                for (ItemStack stack : slots) Block.popResource(server, pos, stack.copyAndClear());
            }
        }
    }
}

/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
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
    private static final TagKey<Item> HANDSTONES = TagKey.create(Registries.ITEM, LFC.id("quern_handstones"));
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
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder loot)
    {
        if (loot.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof QuernEntity quern && quern.unresolved != null) return List.of();
        return super.getDrops(state, loot);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (stack.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof QuernEntity quern)
        {
            if (!stack.is(HANDSTONES) && !Pottery.canGrind(server, stack)) return InteractionResult.PASS;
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

    static final class QuernEntity extends BlockEntity implements MechanicalPart
    {
        private static final int STONE = 0, INPUT = 1, OUTPUT = 2;
        private final NonNullList<ItemStack> slots = NonNullList.withSize(3, ItemStack.EMPTY);
        // Upstream stores a float because each network tick advances by a
        // speed-dependent fraction of one revolution.
        private float remaining;
        private CompoundTag unresolved;
        private boolean needsStateSync = true;
        private float visualAngle, visualSpeed;
        private long visualTick;
        private boolean visualNetwork;
        private final net.dries007.tfc.fabric.rotation.SinkNode node;
        private boolean nodeRegistered;

        private QuernEntity(BlockPos pos, BlockState state)
        {
            super(type, pos, state);
            node = new net.dries007.tfc.fabric.rotation.SinkNode(pos, Direction.UP) {};
        }

        @Override public net.dries007.tfc.fabric.rotation.Node mechanicalNode() { return node; }
        @Override public void mechanicalLoad()
        {
            if (!nodeRegistered && level instanceof ServerLevel server)
                nodeRegistered = net.dries007.tfc.fabric.rotation.RotationNetworkManager.get(server).add(node);
        }
        @Override public void mechanicalUnload()
        {
            if (nodeRegistered && level instanceof ServerLevel server)
                net.dries007.tfc.fabric.rotation.RotationNetworkManager.get(server).remove(node);
            nodeRegistered = false;
        }
        @Override public void setRemoved() { mechanicalUnload(); super.setRemoved(); }

        ItemStack renderItem(int slot) { return unresolved == null ? slots.get(slot) : ItemStack.EMPTY; }
        boolean renderNetwork() { return visualNetwork; }
        float renderAngle(float partialTick)
        {
            final long now = level == null ? visualTick : level.getGameTime();
            return visualAngle + visualSpeed * (Math.max(0, now - visualTick) + partialTick);
        }
        private void syncClient()
        {
            setChanged();
            if (level instanceof ServerLevel server)
                server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
        @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket()
        { return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this); }
        @Override public CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries)
        { return saveCustomOnly(registries); }

        private void updateVisual(ServerLevel level, net.dries007.tfc.fabric.rotation.Rotation rotation)
        {
            final boolean connected = rotation != null;
            final float speed = connected ? rotation.speed() * rotation.direction().getAxisDirection().getStep()
                : remaining > 0 ? (float) (Math.PI * 2d / MANUAL_TICKS) : 0f;
            final boolean changed = connected != visualNetwork || Math.abs(speed - visualSpeed) > 1e-5f;
            if (connected) visualAngle = net.dries007.tfc.fabric.rotation.Rotation.angle(rotation, 0f);
            else if (remaining > 0) visualAngle = (MANUAL_TICKS - remaining) * (float) (Math.PI * 2d / MANUAL_TICKS);
            visualSpeed = speed;
            visualNetwork = connected;
            visualTick = level.getGameTime();
            if (changed || speed != 0f && visualTick % 10 == 0) syncClient();
        }

        private void insert(Player player, ItemStack stack)
        {
            if (unresolved != null) { player.sendOverlayMessage(Component.literal("This quern contains unsupported saved data")); return; }
            if (remaining > 0 || level instanceof ServerLevel server && rotation(server) != null) return;
            final int slot = stack.is(HANDSTONES) ? STONE : INPUT;
            final ItemStack current = slots.get(slot);
            if (!current.isEmpty() && (slot == STONE || !ItemStack.isSameItemSameComponents(current, stack))) return;
            final int limit = slot == STONE ? 1 : Math.min(stack.getMaxStackSize(), 64);
            final int amount = Math.min(stack.getCount(), limit - current.getCount());
            if (amount <= 0) return;
            final ItemStack added = stack.consumeAndReturn(amount, player);
            if (current.isEmpty()) slots.set(slot, added);
            else current.grow(added.getCount());
            if (slot == STONE) updateStone();
            syncClient();
            player.sendOverlayMessage(Component.literal(slot == STONE ? "Handstone fitted" : "Use an empty hand to grind"));
        }

        private void operate(ServerLevel server, Player player)
        {
            if (unresolved != null) { player.sendOverlayMessage(Component.literal("This quern contains unsupported saved data")); return; }
            if (remaining > 0 || rotation(server) != null) return;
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
                startGrinding(server);
            }
            else
            {
                player.sendOverlayMessage(Component.literal(slots.get(STONE).isEmpty() ? "Fit a handstone first" : "Add an ingredient or sneak-use to remove the handstone"));
            }
        }

        private net.dries007.tfc.fabric.rotation.Rotation rotation(ServerLevel server)
        {
            mechanicalLoad();
            return slots.get(STONE).is(HANDSTONES) ? node.rotation() : null;
        }

        private boolean startGrinding(ServerLevel server)
        {
            if (unresolved != null || !slots.get(STONE).is(HANDSTONES) || slots.get(INPUT).isEmpty()
                || !Pottery.canGrind(server, slots.get(INPUT))) return false;
            remaining = MANUAL_TICKS;
            server.playSound(null, worldPosition, TFCSounds.QUERN_DRAG.get(), SoundSource.BLOCKS, 1f,
                1f + (server.getRandom().nextFloat() - server.getRandom().nextFloat()) / 16f);
            updateVisual(server, rotation(server));
            syncClient();
            return true;
        }

        private void take(Player player, int slot)
        {
            if (slots.get(slot).isEmpty()) return;
            player.getInventory().placeItemBackInInventory(ContainerHelper.takeItem(slots, slot), Prediction.SERVER_ONLY);
            if (slot == STONE) updateStone();
            syncClient();
        }

        private void updateStone()
        {
            if (level != null)
            {
                BlockState current = getBlockState();
                BlockState updated = current.setValue(HAS_HANDSTONE, !slots.get(STONE).isEmpty());
                if (current != updated) level.setBlockAndUpdate(worldPosition, updated);
            }
        }

        private static void tick(Level level, BlockPos pos, BlockState state, QuernEntity quern)
        {
            if (quern.unresolved != null || !(level instanceof ServerLevel server)) return;
            if (quern.needsStateSync) { quern.needsStateSync = false; quern.updateStone(); }
            final var rotation = quern.rotation(server);
            quern.updateVisual(server, rotation);
            if (quern.remaining <= 0)
            {
                if (rotation != null && level.getGameTime() % 10 == 0) quern.startGrinding(server);
                return;
            }
            final ItemStack input = quern.slots.get(INPUT);
            final ItemStack stone = quern.slots.get(STONE);
            if (level.getGameTime() % 3 == 0 && !input.isEmpty())
            {
                server.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, input.getItem()),
                    pos.getX() + 0.5, pos.getY() + 0.81, pos.getZ() + 0.5, 2, 0.2, 0.04, 0.2, 0.04);
            }
            quern.remaining -= rotation == null ? 1f : rotation.positiveSpeed() * (MANUAL_TICKS / ((float) Math.PI * 2f));
            quern.setChanged();
            if (quern.remaining > 0) return;
            quern.remaining = 0;
            if (input.isEmpty() || !stone.is(HANDSTONES)) return;
            final ItemStack result = Pottery.grind(server, input);
            if (!result.isEmpty())
            {
                final ItemStack existing = quern.slots.get(OUTPUT);
                if (existing.isEmpty()) quern.slots.set(OUTPUT, result);
                else if (ItemStack.isSameItemSameComponents(existing, result))
                {
                    final int moved = Math.min(result.getCount(), Math.max(0, existing.getMaxStackSize() - existing.getCount()));
                    existing.grow(moved); result.shrink(moved);
                    if (!result.isEmpty()) Block.popResource(server, pos, result);
                }
                else Block.popResource(server, pos, result);
                input.shrink(1);
            }
            stone.hurtAndBreak(1, server, null, broken -> server.playSound(null, pos, SoundEvents.ITEM_BREAK, SoundSource.BLOCKS, 1f, 1f));
            if (stone.isEmpty()) quern.updateStone();
            server.playSound(null, pos, SoundEvents.ARMOR_STAND_FALL, SoundSource.BLOCKS, 0.8f, 1f);
            if (rotation != null) quern.startGrinding(server);
            quern.updateVisual(server, quern.rotation(server));
            quern.syncClient();
        }

        @Override
        protected void saveAdditional(ValueOutput output)
        {
            super.saveAdditional(output);
            if (unresolved != null) output.store("inventory", CompoundTag.CODEC, unresolved);
            else ContainerHelper.saveAllItems(output, slots);
            output.putFloat("recipeTimer", remaining);
            output.putFloat("visualAngle", visualAngle);
            output.putFloat("visualSpeed", visualSpeed);
            output.putLong("visualTick", visualTick);
            output.putBoolean("visualNetwork", visualNetwork);
        }

        @Override
        protected void loadAdditional(ValueInput input)
        {
            super.loadAdditional(input);
            slots.clear();
            final var nested = input.child("inventory");
            final ValueInput inventory = nested.orElse(input);
            final var raw = inventory.read("Items", PotteryLegacyComponents.RAW_TAG);
            // ValueInput.read accepts partial codec results, which silently drops unknown
            // item IDs. Only commit the decoded inventory when every entry is valid.
            final var decoded = raw.flatMap(tag -> ItemStackWithSlot.CODEC.listOf()
                .parse(inventory.lookup().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), tag).result());
            unresolved = null;
            if (raw.isPresent() && (decoded.isEmpty() || (decoded.get().stream().anyMatch(entry -> !entry.isValidInContainer(slots.size()))
                || decoded.get().stream().map(ItemStackWithSlot::slot).distinct().count() != decoded.get().size())))
            {
                unresolved = input.read("inventory", CompoundTag.CODEC).orElseGet(CompoundTag::new);
                unresolved.put("Items", raw.get().copy());
            }
            else if (decoded.isPresent()) for (var entry : decoded.get()) slots.set(entry.slot(), entry.stack());
            remaining = Math.clamp(input.getFloatOr("recipeTimer", 0), 0f, (float) MANUAL_TICKS);
            visualAngle = input.getFloatOr("visualAngle", 0f);
            visualSpeed = input.getFloatOr("visualSpeed", 0f);
            visualTick = input.getLongOr("visualTick", 0);
            visualNetwork = input.getBooleanOr("visualNetwork", false);
            needsStateSync = true;
        }

        @Override
        public void preRemoveSideEffects(BlockPos pos, BlockState state)
        {
            super.preRemoveSideEffects(pos, state);
            if (level instanceof ServerLevel server)
            {
                if (unresolved != null)
                {
                    final ItemStack recovery = new ItemStack(LFC.item("quern"));
                    final CompoundTag data = new CompoundTag();
                    data.put("inventory", unresolved.copy());
                    data.putFloat("recipeTimer", remaining);
                    recovery.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(type, data));
                    Block.popResource(server, pos, recovery);
                }
                else for (ItemStack stack : slots) Block.popResource(server, pos, stack.copyAndClear());
            }
        }
    }
}

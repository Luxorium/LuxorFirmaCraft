/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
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
    private static final VoxelShape STONE_SHAPE = box(3, 10, 3, 13, 13.76, 13), HANDLE = box(4.34, 13.76, 4.34, 5.36, 16.24, 5.36), GRAIN = box(6, 13.76, 6, 10, 16.24, 10);
    private static final VoxelShape COLLISION = Shapes.or(BASE, STONE_SHAPE);
    private static final VoxelShape LOADED = Shapes.join(Shapes.or(COLLISION, HANDLE), GRAIN, net.minecraft.world.phys.shapes.BooleanOp.ONLY_FIRST);
    private enum Part { HANDLE, GRAIN, STONE, BASE }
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
        net.fabricmc.fabric.api.transfer.v1.item.ItemStorage.SIDED.registerForBlockEntity(QuernEntity::storage, type);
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
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        return state.getValue(HAS_HANDSTONE) ? COLLISION : BASE;
    }

    /** A turning stone turns whatever stands on it. */
    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.Entity entity,
        net.minecraft.world.entity.InsideBlockEffectApplier effects, boolean moving)
    {
        if (!(level.getBlockEntity(pos) instanceof QuernEntity quern)) return;
        final float speed = quern.turning();
        if (speed == 0 || !STONE_SHAPE.bounds().inflate(0.01).move(pos).contains(entity.position()) || BASE.bounds().inflate(0.01).move(pos).contains(entity.position())) return;
        turn(level, entity, STONE_SHAPE.bounds().getCenter().add(pos.getX(), pos.getY(), pos.getZ()), (float) Math.toDegrees(speed));
    }
    private static void turn(Level level, net.minecraft.world.entity.Entity entity, net.minecraft.world.phys.Vec3 center, float degrees)
    {
        if (!entity.onGround() || entity.getDeltaMovement().y > 0) return;
        final float facing = (entity.getYHeadRot() + degrees) % 360f;
        entity.setYRot(facing);
        if (level.isClientSide() && entity instanceof Player)
        {
            final var offset = entity.position().subtract(center).normalize();
            entity.setDeltaMovement(entity.getDeltaMovement().add(new net.minecraft.world.phys.Vec3(-offset.z, 0, offset.x).scale(degrees / 48)));
            entity.syncVelocity = true;
        }
        else if (entity instanceof net.minecraft.world.entity.LivingEntity living)
        {
            entity.setYHeadRot(facing);
            entity.setYBodyRot(facing);
            entity.setOnGround(false);
            living.setNoActionTime(20);
            living.syncVelocity = true;
        }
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

    /** Each part of the quern does its own job: turn the handle, fill the hole, fit the stone, or take the result from the base. */
    private static Part part(QuernEntity quern, BlockPos pos, ItemStack held, BlockHitResult result)
    {
        final var hit = result.getLocation();
        final boolean stone = !quern.slots.get(QuernEntity.STONE).isEmpty(), grinding = quern.remaining > 0;
        if (stone)
        {
            if (!grinding && HANDLE.bounds().inflate(0.01).move(pos).contains(hit)) return Part.HANDLE;
            if (!grinding && !held.isEmpty() || !quern.slots.get(QuernEntity.INPUT).isEmpty() && GRAIN.bounds().inflate(0.01).move(pos).contains(hit)) return Part.GRAIN;
        }
        return (stone || held.is(HANDSTONES)) && STONE_SHAPE.bounds().inflate(0.01).move(pos).contains(hit) ? Part.STONE : Part.BASE;
    }

    static VoxelShape selectionShape(Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        if (!(level.getBlockEntity(pos) instanceof QuernEntity quern)) return null;
        final ItemStack main = player.getMainHandItem();
        return switch (part(quern, pos, main.isEmpty() ? player.getOffhandItem() : main, hit))
        {
            case HANDLE -> HANDLE;
            case GRAIN -> GRAIN;
            case STONE -> STONE_SHAPE;
            case BASE -> null;
        };
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (!(level.getBlockEntity(pos) instanceof QuernEntity quern)) return InteractionResult.PASS;
        quern.mechanicalLoad();
        if (quern.unresolved != null)
        {
            if (!level.isClientSide()) player.sendOverlayMessage(Component.literal("This quern contains unsupported saved data"));
            return InteractionResult.FAIL;
        }
        if (quern.remaining > 0) return quern.take(player, QuernEntity.OUTPUT);
        return switch (part(quern, pos, stack, hit))
        {
            case HANDLE -> quern.turnHandle();
            case GRAIN -> stack.isEmpty() ? quern.take(player, QuernEntity.INPUT) : quern.insert(player, hand, stack, QuernEntity.INPUT);
            case STONE -> !player.isShiftKeyDown() && !stack.is(HANDSTONES) ? quern.turnHandle()
                : stack.isEmpty() ? quern.take(player, QuernEntity.STONE) : quern.insert(player, hand, stack, QuernEntity.STONE);
            case BASE -> quern.take(player, QuernEntity.OUTPUT);
        };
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
        float inspectionSpeed() { return visualNetwork ? Math.abs(visualSpeed) : 0; }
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

        float turning()
        {
            return visualNetwork && !slots.get(STONE).isEmpty() ? Math.abs(visualSpeed) : remaining > 0 ? (float) (Math.PI * 2d / MANUAL_TICKS) : 0;
        }

        /** Takes one handstone from a dispenser, if this quern has none. */
        void acceptHandstone(ItemStack stack)
        {
            if (unresolved != null || !slots.get(STONE).isEmpty() || !stack.is(HANDSTONES)) return;
            slots.set(STONE, stack.split(1));
            updateStone();
            syncClient();
        }

        private InteractionResult insert(Player player, InteractionHand hand, ItemStack stack, int slot)
        {
            if (!(level instanceof ServerLevel)) return InteractionResult.SUCCESS;
            final ItemStack current = slots.get(slot);
            final int limit = slot == STONE ? 1 : Math.min(stack.getMaxStackSize(), 64);
            final int amount = Math.min(stack.getCount(), limit - current.getCount());
            if (amount <= 0 || slot == STONE && !stack.is(HANDSTONES) || !current.isEmpty() && !ItemStack.isSameItemSameComponents(current, stack)) return InteractionResult.SUCCESS;
            final ItemStack added = stack.split(amount);
            player.setItemInHand(hand, stack);
            if (current.isEmpty()) slots.set(slot, added);
            else current.grow(amount);
            if (slot == STONE) updateStone();
            syncClient();
            return InteractionResult.SUCCESS;
        }

        private InteractionResult turnHandle()
        {
            if (slots.get(STONE).isEmpty() || slots.get(INPUT).isEmpty()) return InteractionResult.FAIL;
            if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
            return rotation(server) == null && startGrinding(server) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }

        /** Hoppers fill the grain and the stone from the sides, and take the result from below. */
        net.fabricmc.fabric.api.transfer.v1.storage.Storage<net.fabricmc.fabric.api.transfer.v1.item.ItemVariant> storage(Direction side)
        {
            if (side != null && !TFCConfig.SERVER.quernEnableAutomation.get()) return null;
            if (unresolved != null || side == Direction.UP || !(level instanceof ServerLevel)) return null;
            final boolean in = side != Direction.DOWN, out = side == null || side == Direction.DOWN;
            final var parts = new java.util.ArrayList<net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage>();
            for (int index : in ? out ? new int[] {STONE, INPUT, OUTPUT} : new int[] {STONE, INPUT} : new int[] {OUTPUT})
                parts.add(new net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage()
                {
                    @Override protected ItemStack getStack() { return slots.get(index); }
                    @Override protected void setStack(ItemStack stack) { slots.set(index, stack); }
                    @Override protected int getCapacity(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant variant) { return index == STONE ? 1 : super.getCapacity(variant); }
                    @Override protected boolean canInsert(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant variant)
                    { return in && index != OUTPUT && (index == STONE ? variant.toStack().is(HANDSTONES) : true); }
                    @Override protected boolean canExtract(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant variant) { return out && index == OUTPUT || side == null; }
                    @Override protected void onFinalCommit() { if (index == STONE) updateStone(); syncClient(); }
                });
            return new net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage<>(parts);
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

        private InteractionResult take(Player player, int slot)
        {
            if (slots.get(slot).isEmpty()) return InteractionResult.PASS;
            if (!(level instanceof ServerLevel)) return InteractionResult.SUCCESS;
            player.getInventory().placeItemBackInInventory(ContainerHelper.takeItem(slots, slot), Prediction.SERVER_ONLY);
            if (slot == STONE)
            {
                updateStone();
                take(player, INPUT);
            }
            syncClient();
            return InteractionResult.SUCCESS;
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

        private static void particles(ServerLevel level, BlockPos pos, ItemStack item, int count)
        {
            if (item.isEmpty()) return;
            final var random = level.getRandom();
            level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, item.getItem()), pos.getX() + 0.5, pos.getY() + 0.875, pos.getZ() + 0.5, count,
                (random.nextFloat() - random.nextFloat() * 0.5) / 2, random.nextDouble() / 4, (random.nextFloat() - random.nextFloat() * 0.5) / 2, 0.15);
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
            if (!input.isEmpty()) particles(server, pos, input, 1);
            quern.remaining -= rotation == null ? 1f : rotation.positiveSpeed() * (MANUAL_TICKS / ((float) Math.PI * 2f));
            quern.setChanged();
            if (quern.remaining > 0) return;
            quern.remaining = 0;
            final ItemStack result = input.isEmpty() ? ItemStack.EMPTY : Pottery.grind(server, input);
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
            DeviceSounds.play(server, pos, SoundEvents.ARMOR_STAND_FALL);
            final ItemStack worn = stone.copy();
            stone.hurtAndBreak(1, server, null, broken -> {});
            if (stone.isEmpty())
            {
                DeviceSounds.vanilla(server, pos, "block.stone.break");
                DeviceSounds.vanilla(server, pos, "entity.item.break");
                particles(server, pos, worn, 15);
                quern.updateStone();
            }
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

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import net.dries007.tfc.fabric.rotation.Node;
import net.dries007.tfc.fabric.rotation.RotationNetworkManager;
import net.dries007.tfc.fabric.rotation.SourceNode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class MechanicalWindmill extends BaseEntityBlock
{
    static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    static final IntegerProperty COUNT = IntegerProperty.create("count", 1, 5);
    static final TagKey<Item> BLADES = TagKey.create(Registries.ITEM, LFC.id("windmill_blades"));
    private final String wood;
    MechanicalWindmill(Properties p, String wood)
    {
        super(p.mapColor(MapColor.WOOD).strength(9f).noOcclusion().sound(BlockSoundSets.WOOD));
        this.wood = wood;
        registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.X).setValue(COUNT, 1));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(AXIS, COUNT); }
    @Override protected BlockState rotate(BlockState state, Rotation rotation)
    { return state.setValue(AXIS, rotation.rotate(Direction.fromAxisAndDirection(state.getValue(AXIS), Direction.AxisDirection.POSITIVE)).getAxis()); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    { return state.getValue(AXIS) == Direction.Axis.X ? box(0,6,6,16,10,10) : box(6,6,0,10,10,16); }
    @Override protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) { return net.minecraft.world.level.block.RenderShape.INVISIBLE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Data(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual)
    { return level.isClientSide() ? null : createTickerHelper(actual, Mechanical.windmillType, Data::tick); }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    { if (level.getBlockEntity(pos) instanceof Data data && data.invalid) level.destroyBlock(pos, true); }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (!(level.getBlockEntity(pos) instanceof Data data)) return InteractionResult.PASS;
        if (data.unresolved != null) { if (!level.isClientSide()) player.sendOverlayMessage(Component.translatable("tfc.fabric.recovery", state.getBlock().getName())); return InteractionResult.FAIL; }
        if (!stack.isEmpty() && state.getValue(COUNT) < 5 && stack.is(BLADES))
        {
            if (!level.isClientSide() && data.addBlade(stack.copyWithCount(1)))
            {
                if (!player.isCreative()) stack.shrink(1);
                if (level.getBlockState(pos).getValue(COUNT) == 5 && player instanceof net.minecraft.server.level.ServerPlayer server) StoneAdvancements.generic(server, "max_windmill");
            }
            return InteractionResult.SUCCESS;
        }
        if (state.getValue(COUNT) == 5) return removeBlade(level, pos, player, data);
        return InteractionResult.PASS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        if (!(level.getBlockEntity(pos) instanceof Data data)) return InteractionResult.PASS;
        if (data.unresolved != null) { if (!level.isClientSide()) player.sendOverlayMessage(Component.translatable("tfc.fabric.recovery", state.getBlock().getName())); return InteractionResult.FAIL; }
        return removeBlade(level, pos, player, data);
    }
    private InteractionResult removeBlade(Level level, BlockPos pos, Player player, Data data)
    {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        ItemStack blade = data.removeLast();
        if (blade.isEmpty()) return InteractionResult.PASS;
        if (!player.isCreative()) player.getInventory().placeItemBackInInventory(blade, Prediction.SERVER_ONLY);
        if (data.count() == 0)
            level.setBlockAndUpdate(pos, LFC.block("wood/axle/" + wood).defaultBlockState().setValue(MechanicalAxle.AXIS, data.getBlockState().getValue(AXIS)));
        return InteractionResult.SUCCESS;
    }
    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params)
    {
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Data data && data.unresolved != null) return List.of();
        return super.getDrops(state, params);
    }
    static boolean obstructed(ServerLevel level, BlockPos pos, Direction.Axis axis)
    {
        for (int h = -6; h <= 6; h++) for (int y = -6; y <= 6; y++)
        {
            if (h*h + y*y >= 49 || (h == 0 && y == 0)) continue;
            BlockPos at = pos.offset(axis == Direction.Axis.X ? 0 : h, y, axis == Direction.Axis.Z ? 0 : h);
            if (!level.hasChunkAt(at)) return true;
            BlockState state = level.getBlockState(at);
            if (!state.isAir() && !state.getCollisionShape(level, at).isEmpty()) return true;
        }
        return false;
    }
    private static float wind(ServerLevel level, BlockPos pos)
    {
        CalendarDate date = CalendarSystem.now(level);
        return SurvivalWeather.wind(level, pos, date.ticks(), date.daysInMonth()).length();
    }
    static final class Data extends BlockEntity implements MechanicalPart
    {
        private final NonNullList<ItemStack> blades = NonNullList.withSize(5, ItemStack.EMPTY);
        private CompoundTag unresolved;
        private final SourceNode source;
        private boolean registered, invalid, obstructed, needsStateUpdate;
        private boolean visualConnected;
        private float visualAngle, visualSpeed;
        private long visualTick;
        Data(BlockPos pos, BlockState state)
        {
            super(Mechanical.windmillType, pos, state);
            Direction.Axis axis = state.getValue(AXIS);
            source = new SourceNode(pos, Node.ofAxis(axis), Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE), 0) {};
        }
        boolean inspectionObstructed() { return obstructed; }
        float inspectionSpeed() { return visualConnected ? Math.abs(visualSpeed) : 0; }
        int count() { int count = 0; for (ItemStack stack : blades) if (!stack.isEmpty()) count++; return count; }
        ItemStack blade(int index) { return blades.get(index); }
        float visualAngle(float partial)
        {
            if (level == null || !visualConnected) return 0;
            float elapsed = Math.clamp(level.getGameTime() - visualTick + partial, 0f, 30f);
            return (float) Math.IEEEremainder(visualAngle + visualSpeed * elapsed, 2 * Math.PI);
        }
        boolean addBlade(ItemStack stack)
        {
            if (unresolved != null || stack.isEmpty() || !stack.is(BLADES)) return false;
            for (int i = 0; i < blades.size(); i++) if (blades.get(i).isEmpty())
            { blades.set(i, stack.copyWithCount(1)); updateState(); return true; }
            return false;
        }
        ItemStack removeLast()
        {
            for (int i = blades.size()-1; i >= 0; i--) if (!blades.get(i).isEmpty())
            { ItemStack result = ContainerHelper.takeItem(blades, i); updateState(); return result; }
            return ItemStack.EMPTY;
        }
        private void updateState()
        {
            int count = count();
            if (level instanceof ServerLevel server && count > 0)
            {
                BlockState state = getBlockState();
                if (state.getValue(COUNT) != count) server.setBlockAndUpdate(worldPosition, state.setValue(COUNT, count));
            }
            setChanged();
            if (level instanceof ServerLevel server) server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
        @Override public Node mechanicalNode() { return source; }
        @Override public void mechanicalLoad()
        {
            if (registered || invalid || unresolved != null || !(level instanceof ServerLevel server)) return;
            if (RotationNetworkManager.get(server).addSource(source)) registered = true;
            else { invalid = true; server.scheduleTick(worldPosition, getBlockState().getBlock(), 4); }
        }
        @Override public void mechanicalUnload()
        { if (registered && level instanceof ServerLevel server) RotationNetworkManager.get(server).remove(source); registered = false; }
        @Override public void setRemoved() { mechanicalUnload(); super.setRemoved(); }
        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
        @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) { return saveCustomOnly(registries); }
        static void tick(Level world, BlockPos pos, BlockState state, Data data)
        {
            if (!(world instanceof ServerLevel level) || data.unresolved != null) return;
            if (data.invalid) { level.scheduleTick(pos, state.getBlock(), 1); return; }
            if (data.needsStateUpdate) { data.needsStateUpdate = false; data.updateState(); }
            if (data.count() == 0)
            {
                MechanicalWindmill block = (MechanicalWindmill) state.getBlock();
                level.setBlockAndUpdate(pos, LFC.block("wood/axle/" + block.wood).defaultBlockState().setValue(MechanicalAxle.AXIS, state.getValue(AXIS)));
                return;
            }
            data.mechanicalLoad();
            if (level.getGameTime() % 40 == 0) { data.obstructed = obstructed(level, pos, state.getValue(AXIS)); data.setChanged(); }
            net.dries007.tfc.fabric.rotation.Rotation.Tickable rotation = data.source.rotation();
            if (data.obstructed) rotation.setSpeed(0);
            else
            {
                rotation.tick();
                float min = Mth.TWO_PI / 400f, max = Mth.TWO_PI / 160f - min;
                int count = data.count();
                float beforeWind = (count - 1) * max / 4f + (count > 1 ? min : 0f);
                float target = Math.min(wind(level, pos), .5f) * 4f * beforeWind;
                float current = rotation.speed(), step = min / 100f;
                rotation.setSpeed(target > current ? Math.min(target, current + step) : Math.max(target, current - step));
            }
            if (level.getGameTime() % 40 == 0) data.setChanged();
            boolean connected = data.registered && data.source.isConnectedToNetwork();
            long now = level.getGameTime();
            if (connected != data.visualConnected || (connected && now - data.visualTick >= 10))
            {
                data.visualConnected = connected;
                data.visualAngle = net.dries007.tfc.fabric.rotation.Rotation.angle(connected ? rotation : null, 0);
                data.visualSpeed = connected ? rotation.direction().getAxisDirection().getStep() * rotation.speed() : 0;
                if (!Float.isFinite(data.visualAngle) || !Float.isFinite(data.visualSpeed)) { data.visualAngle = 0; data.visualSpeed = 0; }
                data.visualTick = now;
                level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
            }
        }
        @Override protected void loadAdditional(ValueInput input)
        {
            super.loadAdditional(input);
            unresolved = PotterySavedInventory.load(input, "inventory", blades);
            source.rotation().set(input.getFloatOr("rtAngle", 0), input.getFloatOr("rtSpeed", 0));
            invalid = input.getBooleanOr("invalid", false); obstructed = input.getBooleanOr("obstructed", false); needsStateUpdate = true;
            visualConnected = input.getBooleanOr("visualConnected", false); visualAngle = input.getFloatOr("visualAngle", 0); visualSpeed = input.getFloatOr("visualSpeed", 0); visualTick = input.getLongOr("visualTick", 0);
        }
        @Override protected void saveAdditional(ValueOutput out)
        {
            super.saveAdditional(out);
            out.putBoolean("visualConnected", visualConnected); out.putFloat("visualAngle", visualAngle); out.putFloat("visualSpeed", visualSpeed); out.putLong("visualTick", visualTick);
            if (unresolved != null) out.store("inventory", CompoundTag.CODEC, unresolved); else ContainerHelper.saveAllItems(out, blades);
            out.putFloat("rtAngle", source.rotation().angle()); out.putFloat("rtSpeed", source.rotation().speed());
            out.putBoolean("invalid", invalid); out.putBoolean("obstructed", obstructed);
        }
        @Override public void preRemoveSideEffects(BlockPos pos, BlockState state)
        {
            super.preRemoveSideEffects(pos, state);
            if (level instanceof ServerLevel server)
            {
                if (unresolved != null)
                {
                    ItemStack recovery = new ItemStack(state.getBlock().asItem());
                    TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, server.registryAccess());
                    saveCustomOnly(out);
                    recovery.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(Mechanical.windmillType, out.buildResult()));
                    recovery.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(AXIS, state).with(COUNT, state));
                    Block.popResource(server, pos, recovery);
                }
                else for (ItemStack stack : blades) Block.popResource(server, pos, stack.copyAndClear());
            }
        }
    }
}

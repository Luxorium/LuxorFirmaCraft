/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class ForgeBloom extends BaseEntityBlock
{
    static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
    static BlockEntityType<Data> TYPE;
    static void register()
    {
        final Block bloom = LFC.blockOnly("bloom", ForgeBloom::new);
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("bloom"), FabricBlockEntityTypeBuilder.create(Data::new, bloom).build());
        LFC.item("bloom_recovery", p -> new BlockItem(bloom, p.overrideDescription("block.tfc.bloom")));
        LFC.blockOnly("molten", ForgeMolten::new);
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> {
            if (!(state.getBlock() instanceof ForgeBloom) || player.isCreative() || !(be instanceof Data data)
                || data.unknown != null || data.item.isEmpty() || data.count <= 0) return true;
            if (level instanceof ServerLevel server) data.takeOne(server);
            return false;
        });
    }
    ForgeBloom(Properties p) { super(p.requiresCorrectToolForDrops().strength(3f, 6f).noOcclusion()); registerDefaultState(defaultBlockState().setValue(LAYERS, 1)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(LAYERS); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Data(pos, state); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return box(0, 0, 0, 16, state.getValue(LAYERS) * 2, 16); }
    static final class Data extends BlockEntity
    {
        ItemStack item = ItemStack.EMPTY; int count, maxCount; CompoundTag unknown;
        Data(BlockPos pos, BlockState state) { super(TYPE, pos, state); }
        void initialize(ItemStack stack, int total) { item = stack.copyWithCount(1); count = maxCount = total; setChanged(); update(); }
        private void update()
        {
            if (level == null) return;
            if (count <= 0) level.setBlock(worldPosition, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            else level.setBlock(worldPosition, getBlockState().setValue(LAYERS, maxCount <= 8 ? Math.min(8, count) : Math.clamp(8 * count / maxCount, 1, 8)), Block.UPDATE_ALL);
        }
        void takeOne(ServerLevel level)
        {
            if (unknown != null || count <= 0 || item.isEmpty()) return;
            BlockPos drop = worldPosition;
            for (var direction : net.minecraft.core.Direction.Plane.HORIZONTAL)
                if (level.getBlockState(worldPosition.relative(direction)).getBlock() instanceof ForgeBloomery) { drop = worldPosition.relative(direction); break; }
            Block.popResource(level, drop, item.copyWithCount(1)); count--; setChanged(); update();
        }
        @Override protected void loadAdditional(ValueInput in)
        {
            super.loadAdditional(in); count = Math.max(0, in.getIntOr("count", 0)); maxCount = Math.max(count, in.getIntOr("maxCount", count));
            unknown = in.read("item", CompoundTag.CODEC).orElse(null); item = ItemStack.EMPTY;
            if (unknown != null)
            {
                final var parsed = ItemStack.CODEC.parse(in.lookup().createSerializationContext(NbtOps.INSTANCE), unknown).result();
                if (parsed.isPresent()) { item = parsed.get(); unknown = null; }
            }
        }
        @Override protected void saveAdditional(ValueOutput out)
        {
            super.saveAdditional(out); out.putInt("count", count); out.putInt("maxCount", maxCount);
            if (unknown != null) out.store("item", CompoundTag.CODEC, unknown); else if (!item.isEmpty()) out.store("item", ItemStack.CODEC, item);
        }
        @Override public void preRemoveSideEffects(BlockPos pos, BlockState state)
        {
            super.preRemoveSideEffects(pos, state);
            if (!(level instanceof ServerLevel)) return;
            if (unknown != null)
            {
                final CompoundTag saved = new CompoundTag(); saved.put("item", unknown.copy()); saved.putInt("count", count); saved.putInt("maxCount", maxCount);
                final ItemStack recovery = new ItemStack(LFC.item("bloom_recovery")); recovery.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(TYPE, saved));
                Block.popResource(level, pos, recovery); unknown = null;
            }
            else while (count > 0 && !item.isEmpty()) { int n = Math.min(count, item.getMaxStackSize()); Block.popResource(level, pos, item.copyWithCount(n)); count -= n; }
        }
    }
}

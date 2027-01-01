/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Snow and ice which preserve the plant or other block hidden under them. */
public final class WeatherPiles
{
    private static Block snow, ice;
    private static BlockEntityType<Data> type;
    public static void register()
    {
        snow = LFC.block("snow_pile", p -> new Snow(p.forceSolidOff().mapColor(net.minecraft.world.level.material.MapColor.SNOW).sound(net.minecraft.world.level.block.sounds.BlockSoundSets.SNOW).replaceable().pushReaction(PushReaction.POPPED).requiresCorrectToolForDrops().randomTicks().strength(.1f)));
        ice = LFC.block("ice_pile", p -> new Ice(p.mapColor(net.minecraft.world.level.material.MapColor.ICE).sound(net.minecraft.world.level.block.sounds.BlockSoundSets.GLASS).noOcclusion().randomTicks().strength(.5f).friction(.98f)));
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("pile"), FabricBlockEntityTypeBuilder.create(Data::new, snow, ice).build());
    }
    public static Block snow() { return snow; }
    public static Block ice() { return ice; }
    public static boolean isPile(BlockState state) { return state.is(snow) || state.is(ice); }
    public static boolean isIce(BlockState state) { return state.is(ice); }

    public static final class Data extends BlockEntity
    {
        // A new pile has nothing underneath. A present but unknown saved state
        // stays unresolved so restoration cannot discard an add-on's block.
        private BlockState internal = Blocks.AIR.defaultBlockState(), above;
        private CompoundTag unresolvedInternal, unresolvedAbove;
        public Data(BlockPos pos, BlockState state) { super(type, pos, state); }
        void set(BlockState internal, BlockState above)
        {
            if (internal.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, LFC.id("converts_to_humus"))))
            {
                // Retain the covered block until the original humus block is available.
                var humus = BuiltInRegistries.BLOCK.getOptional(LFC.id("groundcover/humus"));
                if (humus.isPresent()) internal = humus.get().defaultBlockState();
            }
            internal = hidden(internal);
            this.internal = internal; this.above = above == null ? null : hidden(above); setChanged();
        }
        private static BlockState hidden(BlockState state)
        {
            if (state.getBlock() instanceof WildPlant.Crop) return state.setValue(WildPlant.Crop.MATURE, false);
            if (state.getBlock() instanceof WildPlant.Grass && !(state.getBlock() instanceof WildPlant.TallGrass))
                return state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AGE_3, 0);
            return state;
        }
        @Override protected void loadAdditional(ValueInput in)
        {
            super.loadAdditional(in);
            var raw = in.read("internalState", CompoundTag.CODEC).orElse(null);
            internal = raw == null ? Blocks.AIR.defaultBlockState() : read(in, raw);
            unresolvedInternal = internal == null ? raw : null;
            raw = in.read("aboveState", CompoundTag.CODEC).orElse(null);
            above = read(in, raw); unresolvedAbove = above == null ? raw : null;
        }
        private static BlockState read(ValueInput in, CompoundTag raw)
        {
            if (raw == null) return null;
            CompoundTag converted = raw.copy();
            if (converted.contains("Name")) converted.put("id", converted.remove("Name"));
            if (converted.contains("Properties")) converted.put("properties", converted.remove("Properties"));
            String blockName = converted.getStringOr("id", "");
            var blockId = net.minecraft.resources.Identifier.tryParse(blockName);
            // A missing upstream/modded block must not silently become the default air block.
            if (blockId == null || !BuiltInRegistries.BLOCK.containsKey(blockId)) return null;
            return BlockState.CODEC.parse(in.lookup().createSerializationContext(NbtOps.INSTANCE), converted).result().orElse(null);
        }
        @Override protected void saveAdditional(ValueOutput out)
        {
            super.saveAdditional(out);
            if (unresolvedInternal != null) out.store("internalState", CompoundTag.CODEC, unresolvedInternal);
            else if (internal != null) out.store("internalState", BlockState.FULL_CODEC, internal);
            if (unresolvedAbove != null) out.store("aboveState", CompoundTag.CODEC, unresolvedAbove);
            else if (above != null) out.store("aboveState", BlockState.FULL_CODEC, above);
        }
        boolean resolved() { return internal != null && unresolvedAbove == null; }
    }
    public static boolean restore(Level level, BlockPos pos)
    {
        if (!(level.getBlockEntity(pos) instanceof Data data) || !data.resolved()) return false;
        BlockState internal = data.internal, above = data.above;
        level.setBlock(pos, internal, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        if (above != null && level.isEmptyBlock(pos.above())) level.setBlock(pos.above(), above, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        internal.updateNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
        level.getBlockState(pos.above()).updateNeighbourShapes(level, pos.above(), Block.UPDATE_CLIENTS);
        level.updateNeighborsAt(pos, internal.getBlock(), null);
        if (above != null) level.updateNeighborsAt(pos.above(), above.getBlock(), null);
        if (internal.getFluidState().getType() == Fluids.WATER) level.scheduleTick(pos, Fluids.WATER, 1);
        return true;
    }
    static void place(ServerLevel level, BlockPos pos, BlockState internal, BlockState above, boolean frozen)
    {
        Block block = frozen ? ice : snow;
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        if (level.getBlockEntity(pos) instanceof Data data) data.set(internal, above);
        if (above != null) level.removeBlock(pos.above(), false);
        level.updateNeighborsAt(pos, block, null);
        if (above != null) level.updateNeighborsAt(pos.above(), Blocks.AIR, null);
    }
    public static boolean breakPile(ServerLevel level, BlockPos pos, BlockState state)
    {
        if (state.is(snow) && state.getValue(SnowLayerBlock.LAYERS) > 1)
            return level.setBlock(pos, state.setValue(SnowLayerBlock.LAYERS, state.getValue(SnowLayerBlock.LAYERS) - 1), Block.UPDATE_ALL);
        return restore(level, pos);
    }
    private static final class Snow extends SnowLayerBlock implements EntityBlock
    {
        Snow(BlockBehaviour.Properties properties) { super(properties); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Data(pos, state); }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        { if (level.getBrightness(LightLayer.BLOCK, pos) > 11) breakPile(level, pos, state); }
        @Override protected boolean canBeReplaced(BlockState state, net.minecraft.world.item.context.BlockPlaceContext context)
        {
            return context.getItemInHand().is(Blocks.SNOW.asItem()) && state.getValue(LAYERS) < 8
                && (!context.replacingClickedOnBlock() || context.getClickedFace() == net.minecraft.core.Direction.UP);
        }
        @Override protected net.minecraft.world.item.ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader level, BlockPos pos, BlockState state, boolean includeData)
        { return new net.minecraft.world.item.ItemStack(Blocks.SNOW); }
    }
    private static final class Ice extends IceBlock implements EntityBlock
    {
        Ice(BlockBehaviour.Properties properties) { super(properties); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Data(pos, state); }
        @Override protected void melt(BlockState state, Level level, BlockPos pos) { restore(level, pos); }
        @Override protected net.minecraft.world.item.ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader level, BlockPos pos, BlockState state, boolean includeData)
        { return new net.minecraft.world.item.ItemStack(Blocks.ICE); }
    }
    private WeatherPiles() {}
}

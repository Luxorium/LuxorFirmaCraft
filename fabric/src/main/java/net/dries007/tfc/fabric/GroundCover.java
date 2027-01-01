/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class GroundCover
{
    private static final String[] WOODS = {"acacia", "ash", "aspen", "birch", "blackwood", "chestnut", "douglas_fir", "hickory", "kapok", "mangrove", "maple", "oak", "palm", "pine", "rosewood", "sequoia", "spruce", "sycamore", "white_cedar", "willow"};
    static void register()
    {
        LFC.blockOnly("groundcover/bone", p -> new Cover(p, box(5, 0, 5, 11, 4, 11)));
        LFC.blockOnly("groundcover/rotten_flesh", p -> new Cover(p, box(2, 0, 2, 14, 2, 14)));
        LFC.block("groundcover/pinecone", p -> new Cover(p, box(5, 0, 5, 11, 2, 11)));
        for (String shell : new String[]{"mollusk", "clam", "mussel"})
            LFC.block("groundcover/" + shell, p -> new Cover(p, box(5, 0, 5, 11, 2, 11)));
        LFC.block("groundcover/sea_urchin", p -> new Cover(p, box(5, 0, 5, 11, 4, 11)));
        for (String name : new String[]{"feather", "stick"})
            LFC.blockOnly("groundcover/" + name, p -> new Cover(p, box(2, 0, 2, 14, 2, 14)));
        LFC.blockOnly("groundcover/flint", p -> new Cover(p, box(5, 0, 5, 11, 2, 11)));
        LFC.blockOnly("groundcover/salt_lick", p -> new Cover(p, box(0, 0, 0, 16, 1, 16)));
        LFC.block("groundcover/driftwood", p -> new Cover(p, box(2, 0, 2, 14, 2, 14)));
        for (String name : new String[]{"guano", "humus"})
            LFC.block("groundcover/" + name, p -> new Cover(p, box(0, 0, 0, 16, 1, 16)));
        for (String name : new String[]{"obsidian_shard", "pumice"})
            LFC.block("groundcover/" + name, p -> new Cover(p, box(5, 0, 5, 11, 2, 11)));
        for (String wood : WOODS)
        {
            final Block leaves = LFC.block("wood/fallen_leaves/" + wood, p -> new Fallen(p, wood));
            FlammableBlockRegistry.getDefaultInstance().add(leaves, 30, 60);
        }
        LFC.block("calcite", Crystal::new);
        GroundFruit.register();
    }
    private static VoxelShape box(double x, double y, double z, double x2, double y2, double z2) { return Block.box(x,y,z,x2,y2,z2); }

    private static class Cover extends GroundFluidBlock
    {
        private final VoxelShape shape;
        Cover(Properties p, VoxelShape shape) { this(p.mapColor(MapColor.PLANT).sound(BlockSoundSets.NETHER_WART), shape, PushReaction.POPPED); }
        Cover(Properties p, VoxelShape shape, PushReaction reaction)
        {
            super(p.strength(0.05f, 0).noCollision().pushReaction(reaction));
            this.shape = shape;
            registerDefaultState(defaultBlockState().setValue(FLUID, Content.EMPTY));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FLUID); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c)
        {
            return withPlacementFluid(defaultBlockState(), c.getLevel().getFluidState(c.getClickedPos()));
        }
        private static boolean washesAway(FluidState fluid)
        {
            return fluid.getType() instanceof FlowingFluid && Content.of(fluid) == null;
        }

        @Override
        public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
        {
            return washesAway(fluid) || super.canPlaceLiquid(entity, level, pos, state, fluid);
        }

        @Override
        public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
        {
            if (!washesAway(fluid)) return super.placeLiquid(level, pos, state, fluid);
            final boolean drops = level instanceof ServerLevel server && server.getServer().isSameThread();
            level.destroyBlock(pos, level.isClientSide() || drops);
            return level.setBlock(pos, fluid.createLegacyBlock(), UPDATE_CLIENTS);
        }

        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return shape; }
        @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p) { return l.getBlockState(p.below()).isFaceSturdy(l, p.below(), Direction.UP); }
        @Override protected BlockState updateShape(BlockState s, LevelReader l, ScheduledTickAccess ticks, BlockPos p, Direction d, BlockPos n, BlockState neighbor, RandomSource random)
        {
            if (!s.getFluidState().isEmpty()) ticks.scheduleTick(p, s.getFluidState().getType(), s.getFluidState().getType().getTickDelay(l));
            return canSurvive(s, l, p) ? s : s.getFluidState().createLegacyBlock();
        }
        @Override protected InteractionResult useItemOn(ItemStack held, BlockState s, Level l, BlockPos p, Player player, InteractionHand hand, BlockHitResult hit) { return useWithoutItem(s,l,p,player,hit); }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player player, BlockHitResult hit)
        {
            if (l instanceof ServerLevel server && server.mayInteract(player,p))
            {
                final var drops = player.isCreative() ? java.util.List.<ItemStack>of() : getDrops(s, server, p, null, player, ItemStack.EMPTY);
                if (server.setBlock(p, s.getFluidState().createLegacyBlock(), UPDATE_ALL))
                    drops.forEach(drop -> player.getInventory().placeItemBackInInventory(drop, Prediction.SERVER_ONLY));
            }
            return InteractionResult.SUCCESS;
        }
        @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData)
        {
            final String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(this).getPath();
            return switch (path)
            {
                case "groundcover/bone" -> new ItemStack(Items.BONE);
                case "groundcover/rotten_flesh" -> new ItemStack(Items.ROTTEN_FLESH);
                case "groundcover/feather" -> new ItemStack(Items.FEATHER);
                case "groundcover/flint" -> new ItemStack(Items.FLINT);
                case "groundcover/stick" -> new ItemStack(Items.STICK);
                case "groundcover/salt_lick" -> new ItemStack(LFC.item("powder/salt"));
                default -> super.getCloneItemStack(level, pos, state, includeData);
            };
        }
    }
    static Block twig(Block.Properties properties)
    {
        return new Cover(properties.noOcclusion().ignitedByLava().sound(BlockSoundSets.WOOD), box(2, 0, 2, 14, 2, 14), PushReaction.PUSH_PULL);
    }

    static boolean isFallenLeaves(net.minecraft.world.level.block.state.BlockState state) { return state.getBlock() instanceof Fallen; }
    private static final class Fallen extends Cover implements FoliageBlock
    {
        private static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
        private final String wood;
        Fallen(Properties p, String wood) { super(p.noOcclusion().ignitedByLava().randomTicks().sound(BlockSoundSets.CROP), Shapes.block(), PushReaction.PUSH_PULL); this.wood = wood; registerDefaultState(defaultBlockState().setValue(LAYERS,1)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { super.createBlockStateDefinition(b); b.add(LAYERS); }
        @Override
        protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            if (state.getValue(LAYERS) == 8)
            {
                final WoodWater.Content content = WoodWater.of(state.getFluidState());
                if (content != WoodWater.Content.EMPTY || state.getFluidState().isEmpty())
                    return LFC.block("wood/leaves/" + wood).defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true).setValue(WoodWater.FLUID, content);
            }
            return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
        }

        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return box(0,0,0,16,s.getValue(LAYERS)*2,16); }
        @Override protected InteractionResult useItemOn(ItemStack held, BlockState s, Level l, BlockPos p, Player player, InteractionHand hand, BlockHitResult hit)
        {
            int layers = s.getValue(LAYERS);
            if (held.is(asItem()) && layers < 8)
            {
                final WoodWater.Content fluid = WoodWater.of(s.getFluidState());
                if (layers == 7 && fluid == WoodWater.Content.EMPTY && !s.getFluidState().isEmpty()) return InteractionResult.PASS;
                if (l instanceof ServerLevel && l.mayInteract(player,p))
                {
                    final BlockState next = layers == 7
                        ? LFC.block("wood/leaves/" + wood).defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true).setValue(WoodWater.FLUID, fluid)
                        : s.setValue(LAYERS, layers + 1);
                    if (l.setBlockAndUpdate(p,next) && !player.isCreative()) held.shrink(1);
                }
                return InteractionResult.SUCCESS;
            }
            return layers == 1 ? super.useItemOn(held,s,l,p,player,hand,hit) : InteractionResult.PASS;
        }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player player, BlockHitResult hit)
        { return s.getValue(LAYERS) == 1 ? super.useWithoutItem(s,l,p,player,hit) : InteractionResult.PASS; }
    }
    private static final class Crystal extends GroundFluidBlock
    {
        private static final BooleanProperty TIP = BooleanProperty.create("tip");
        Crystal(Properties p) { super(p.mapColor(MapColor.ICE).pushReaction(PushReaction.POPPED).noLootTable().strength(0.2f).sound(TFCSounds.THIN)); registerDefaultState(defaultBlockState().setValue(FLUID,Content.EMPTY).setValue(TIP,false)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FLUID,TIP); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return withPlacementFluid(defaultBlockState().setValue(TIP,true), c.getLevel().getFluidState(c.getClickedPos())); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return s.getValue(TIP) ? Shapes.or(box(2,5,2,14,16,14),box(4,2,4,12,5,12)) : box(2,0,2,14,16,14); }
        @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p) { BlockState above = l.getBlockState(p.above()); return above.is(this) || above.isFaceSturdy(l,p.above(),Direction.DOWN); }
        @Override protected BlockState updateShape(BlockState s, LevelReader l, ScheduledTickAccess ticks, BlockPos p, Direction d, BlockPos n, BlockState neighbor, RandomSource random)
        {
            if (!s.getFluidState().isEmpty()) ticks.scheduleTick(p,s.getFluidState().getType(),s.getFluidState().getType().getTickDelay(l));
            if (d == Direction.UP && !canSurvive(s,l,p)) ticks.scheduleTick(p,this,1);
            return d == Direction.DOWN ? s.setValue(TIP,!neighbor.is(this)) : s;
        }
        @Override protected void tick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) { if (!canSurvive(s,l,p)) l.destroyBlock(p,false); }
        @Override protected void onProjectileHit(Level l, BlockState s, BlockHitResult hit, Projectile projectile) { if (l instanceof ServerLevel server && projectile.mayInteract(server,hit.getBlockPos()) && projectile.getType().builtInRegistryHolder().is(EntityTypeTags.IMPACT_PROJECTILES)) l.destroyBlock(hit.getBlockPos(),false,projectile); }
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

final class MarineVegetation
{
    private static final EnumProperty<GroundFluidBlock.Content> SALT = EnumProperty.create("fluid", GroundFluidBlock.Content.class,
        content -> content == GroundFluidBlock.Content.EMPTY || content == GroundFluidBlock.Content.SALT_WATER);
    private static final TagKey<Block> GRAVEL = TagKey.create(Registries.BLOCK, net.minecraft.resources.Identifier.parse("c:gravels"));
    private static final TagKey<Block> SAND = TagKey.create(Registries.BLOCK, net.minecraft.resources.Identifier.parse("c:sands"));

    static void register()
    {
        KelpColumns.register();
        LFC.blockOnly("plant/giant_kelp_plant", Body::new);
        LFC.block("plant/giant_kelp_flower", Flower::new);
        LFC.block("groundcover/seaweed", Seaweed::new);
    }

    private static boolean substrate(BlockState state)
    { return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(GRAVEL) || state.is(SAND); }
    private static boolean water(LevelReader level, BlockPos pos)
    { return level.getFluidState(pos).getType() == RiverWater.SALT && level.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.LiquidBlock; }
    private static Block body() { return LFC.block("plant/giant_kelp_plant"); }
    private static Block flower() { return LFC.block("plant/giant_kelp_flower"); }
    private static boolean part(BlockState state) { return state.is(body()) || state.is(flower()); }

    private static class Seaweed extends GroundFluidBlock
    {
        Seaweed(Properties p) { super(p.mapColor(MapColor.PLANT).strength(0.05f, 0).sound(BlockSoundSets.NETHER_WART).noCollision().pushReaction(PushReaction.POPPED)); registerDefaultState(defaultBlockState().setValue(FLUID, Content.EMPTY)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FLUID); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return withPlacementFluid(defaultBlockState(), c.getLevel().getFluidState(c.getClickedPos())); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return box(2, 0, 2, 14, 2, 14); }
        @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p) { return l.getBlockState(p.below()).isFaceSturdy(l, p.below(), Direction.UP); }
        @Override protected BlockState updateShape(BlockState s, LevelReader l, ScheduledTickAccess ticks, BlockPos p, Direction d, BlockPos n, BlockState neighbor, RandomSource random)
        {
            if (!s.getFluidState().isEmpty()) ticks.scheduleTick(p, s.getFluidState().getType(), s.getFluidState().getType().getTickDelay(l));
            return s.canSurvive(l, p) ? s : s.getFluidState().createLegacyBlock();
        }
        @Override protected InteractionResult useItemOn(ItemStack held, BlockState s, Level l, BlockPos p, Player player, InteractionHand hand, BlockHitResult hit) { return useWithoutItem(s, l, p, player, hit); }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player player, BlockHitResult hit)
        {
            if (l instanceof ServerLevel server && server.mayInteract(player, p))
            {
                final var drops = player.isCreative() ? java.util.List.<ItemStack>of() : getDrops(s, server, p, null, player, ItemStack.EMPTY);
                if (server.setBlock(p, s.getFluidState().createLegacyBlock(), UPDATE_ALL)) drops.forEach(drop -> player.getInventory().placeItemBackInInventory(drop, Prediction.SERVER_ONLY));
            }
            return InteractionResult.SUCCESS;
        }
    }

    private abstract static class SaltPlant extends Block implements LiquidBlockContainer, BucketPickup
    {
        SaltPlant(Properties p) { super(p.mapColor(MapColor.PLANT).strength(1).sound(BlockSoundSets.WET_GRASS).noCollision().noOcclusion().pushReaction(PushReaction.POPPED).randomTicks()); }
        @Override protected FluidState getFluidState(BlockState state) { return state.getValue(SALT).state(); }
        @Override public boolean canPlaceLiquid(LivingEntity e, BlockGetter l, BlockPos p, BlockState s, FluidState fluid)
        { return s.getValue(SALT) == GroundFluidBlock.Content.EMPTY && fluid.isSource() && fluid.getType() == RiverWater.SALT; }
        @Override public boolean placeLiquid(LevelAccessor l, BlockPos p, BlockState s, FluidState f)
        { if (!canPlaceLiquid(null,l,p,s,f)) return false; if (!l.isClientSide()) { l.setBlock(p,s.setValue(SALT,GroundFluidBlock.Content.SALT_WATER),UPDATE_ALL); l.scheduleTick(p,f.getType(),f.getType().getTickDelay(l)); } return true; }
        @Override public ItemStack pickupBlock(LivingEntity e, LevelAccessor l, BlockPos p, BlockState s)
        { if (s.getValue(SALT) == GroundFluidBlock.Content.EMPTY) return ItemStack.EMPTY; l.setBlock(p,s.setValue(SALT,GroundFluidBlock.Content.EMPTY),UPDATE_ALL); return GroundFluidBlock.Content.SALT_WATER.bucket(); }
        @Override public Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
        @Override protected void tick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) { if (!s.canSurvive(l,p)) l.destroyBlock(p,true); }
    }

    private static final class Body extends SaltPlant
    {
        Body(Properties p)
        {
            super(p); BlockState s = defaultBlockState().setValue(SALT, GroundFluidBlock.Content.EMPTY);
            for (Direction d : Direction.values()) s = s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), false);
            registerDefaultState(s);
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b)
        { b.add(SALT, PipeBlock.NORTH, PipeBlock.EAST, PipeBlock.SOUTH, PipeBlock.WEST, PipeBlock.UP, PipeBlock.DOWN); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c)
        {
            VoxelShape shape = box(5.5,5.5,5.5,10.5,10.5,10.5);
            if (s.getValue(PipeBlock.DOWN)) shape = Shapes.or(shape, box(5.5,0,5.5,10.5,5.5,10.5));
            if (s.getValue(PipeBlock.UP)) shape = Shapes.or(shape, box(5.5,10.5,5.5,10.5,16,10.5));
            if (s.getValue(PipeBlock.NORTH)) shape = Shapes.or(shape, box(5.5,5.5,0,10.5,10.5,5.5));
            if (s.getValue(PipeBlock.SOUTH)) shape = Shapes.or(shape, box(5.5,5.5,10.5,10.5,10.5,16));
            if (s.getValue(PipeBlock.WEST)) shape = Shapes.or(shape, box(0,5.5,5.5,5.5,10.5,10.5));
            if (s.getValue(PipeBlock.EAST)) shape = Shapes.or(shape, box(10.5,5.5,5.5,16,10.5,10.5));
            return shape;
        }
        private BlockState connected(BlockGetter level, BlockPos pos, GroundFluidBlock.Content fluid)
        {
            BlockState state = defaultBlockState().setValue(SALT, fluid);
            for (Direction d : Direction.values())
            {
                BlockState neighbor = level.getBlockState(pos.relative(d));
                state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), d == Direction.DOWN ? neighbor.is(body()) || substrate(neighbor) : part(neighbor));
            }
            return state;
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c)
        { return water(c.getLevel(), c.getClickedPos()) ? connected(c.getLevel(), c.getClickedPos(), GroundFluidBlock.Content.SALT_WATER) : null; }
        @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p)
        {
            if (s.getValue(SALT) != GroundFluidBlock.Content.SALT_WATER) return false;
            if (l.getBlockState(p.below()).is(body()) || substrate(l.getBlockState(p.below()))) return true;
            for (Direction d : Direction.Plane.HORIZONTAL)
            { BlockPos n = p.relative(d); if (part(l.getBlockState(n)) && (l.getBlockState(n.below()).is(body()) || substrate(l.getBlockState(n.below())))) return true; }
            return false;
        }
        @Override protected BlockState updateShape(BlockState s, LevelReader l, ScheduledTickAccess ticks, BlockPos p, Direction d, BlockPos n, BlockState neighbor, RandomSource r)
        {
            if (!s.getFluidState().isEmpty()) ticks.scheduleTick(p, s.getFluidState().getType(), s.getFluidState().getType().getTickDelay(l));
            if (!s.canSurvive(l,p)) { ticks.scheduleTick(p,this,1); return s; }
            return s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), d == Direction.DOWN ? neighbor.is(body()) || substrate(neighbor) : part(neighbor));
        }
    }

    private static final class Flower extends SaltPlant
    {
        Flower(Properties p) { super(p); registerDefaultState(defaultBlockState().setValue(SALT, GroundFluidBlock.Content.EMPTY).setValue(BlockStateProperties.AGE_5, 0).setValue(BlockStateProperties.FACING, Direction.UP)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(SALT, BlockStateProperties.AGE_5, BlockStateProperties.FACING); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return box(1,1,1,15,15,15); }
        @Override protected boolean isRandomlyTicking(BlockState s) { return s.getValue(BlockStateProperties.AGE_5) < 5; }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c)
        {
            if (!water(c.getLevel(), c.getClickedPos())) return null;
            Direction facing = c.getClickedFace();
            return defaultBlockState().setValue(SALT,GroundFluidBlock.Content.SALT_WATER).setValue(BlockStateProperties.FACING,
                c.getLevel().getBlockState(c.getClickedPos().relative(facing.getOpposite())).is(body()) ? facing : Direction.UP);
        }
        @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p)
        {
            if (s.getValue(SALT) != GroundFluidBlock.Content.SALT_WATER) return false;
            BlockState below = l.getBlockState(p.below());
            if (below.is(body()) || substrate(below)) return true;
            if (!water(l,p.below())) return false;
            boolean found = false;
            for (Direction d : Direction.Plane.HORIZONTAL)
            {
                BlockPos n = p.relative(d);
                if (l.getBlockState(n).is(body())) { if (found) return false; found = true; }
                else if (!water(l,n)) return false;
            }
            return found;
        }
        @Override protected BlockState updateShape(BlockState s, LevelReader l, ScheduledTickAccess ticks, BlockPos p, Direction d, BlockPos n, BlockState neighbor, RandomSource r)
        { if (!s.getFluidState().isEmpty()) ticks.scheduleTick(p,s.getFluidState().getType(),s.getFluidState().getType().getTickDelay(l)); if (!s.canSurvive(l,p)) ticks.scheduleTick(p,this,1); return s; }
        @Override protected void randomTick(BlockState s, ServerLevel l, BlockPos p, RandomSource r)
        {
            BlockPos above = p.above();
            if (!water(l,above) || above.getY() >= l.getMaxY() || r.nextDouble() >= TFCConfig.SERVER.plantLongGrowthChance.get()) return;
            int age = s.getValue(BlockStateProperties.AGE_5); if (age >= 5) return;
            boolean grow = false, ground = false; BlockState below = l.getBlockState(p.below());
            if (substrate(below)) grow = true;
            else if (below.is(body()))
            {
                int depth = 1;
                for (int k = 0; k < 4; k++) { BlockState next = l.getBlockState(p.below(depth + 1)); if (!next.is(body())) { ground = substrate(next); break; } depth++; }
                if (depth < 2 || depth <= r.nextInt(ground ? 5 : 4)) grow = true;
            }
            else if (water(l,p.below())) grow = true;
            if (grow && neighborsWater(l,above,null) && water(l,p.above(2))) { setBody(l,p); setFlower(l,above,age,Direction.UP); }
            else if (age < 4)
            {
                int tries = r.nextInt(4) + (ground ? 1 : 0); boolean found = false;
                for (int i=0;i<tries;i++) { Direction d=Direction.Plane.HORIZONTAL.getRandomDirection(r); BlockPos n=p.relative(d); if (water(l,n) && water(l,n.below()) && neighborsWater(l,n,d.getOpposite())) { setFlower(l,n,age+1,d); found=true; } }
                if (found) setBody(l,p); else setFlower(l,p,5,s.getValue(BlockStateProperties.FACING));
            }
            else setFlower(l,p,5,s.getValue(BlockStateProperties.FACING));
        }
    }

    private static boolean neighborsWater(LevelReader level, BlockPos pos, Direction except)
    { for (Direction d : Direction.Plane.HORIZONTAL) if (d != except && !water(level,pos.relative(d))) return false; return true; }
    private static void setBody(LevelAccessor level, BlockPos pos)
    { level.setBlock(pos, ((Body) body()).connected(level,pos,GroundFluidBlock.Content.SALT_WATER), 2); }
    private static boolean setFlower(LevelAccessor level, BlockPos pos, int age, Direction facing)
    {
        BlockState state = flower().defaultBlockState().setValue(SALT,GroundFluidBlock.Content.SALT_WATER).setValue(BlockStateProperties.AGE_5,age).setValue(BlockStateProperties.FACING,facing);
        if (!state.canSurvive(level,pos)) return false;
        return level.setBlock(pos,state,2);
    }

    static boolean generate(LevelAccessor level, BlockPos pos, RandomSource random, int seaLevel)
    {
        if (!water(level,pos)) return false;
        final BlockState old = level.getBlockState(pos);
        setBody(level,pos);
        if (level.getBlockState(pos).canSurvive(level,pos) && grow(level,pos,random,pos,0,seaLevel)) return true;
        level.setBlock(pos,old,3);
        return false;
    }

    private static boolean grow(LevelAccessor level, BlockPos branch, RandomSource random, BlockPos root, int depth, int seaLevel)
    {
        int height = random.nextInt(5) + 1 + (depth == 0 ? 1 : 0);
        for (int y=0;y<height;y++)
        {
            BlockPos at=branch.above(y+1);
            if (!water(level,at) || !neighborsWater(level,at,null) || at.getY() >= seaLevel-2) return false;
            if (at.getY() == seaLevel-3) { if (!setFlower(level,at,5,Direction.UP)) return false; }
            else setBody(level,at);
            setBody(level,at.below());
        }
        boolean continued=false;
        if (depth<4)
        {
            int attempts=random.nextInt(4)+(depth==0?1:0);
            for (int i=0;i<attempts;i++)
            {
                Direction d=Direction.Plane.HORIZONTAL.getRandomDirection(random); BlockPos at=branch.above(height).relative(d);
                if (Math.abs(at.getX()-root.getX())<8 && Math.abs(at.getZ()-root.getZ())<8 && water(level,at) && water(level,at.below()) && neighborsWater(level,at,d.getOpposite()))
                { continued=true; setBody(level,at); setBody(level,at.relative(d.getOpposite())); grow(level,at,random,root,depth+1,seaLevel); }
            }
        }
        if (!continued) level.setBlock(branch.above(height),flower().defaultBlockState().setValue(SALT,GroundFluidBlock.Content.SALT_WATER).setValue(BlockStateProperties.AGE_5,random.nextInt(10)==1?3:5),2);
        return true;
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Source saltwater and freshwater plants with the appropriate fluid and paired-part states. */
final class AquaticAdditional
{
    private static final TagKey<Block> SEA_GROUND = TagKey.create(Registries.BLOCK, LFC.id("sea_bush_plantable_on"));
    private static final TagKey<Block> HALOPHYTE = TagKey.create(Registries.BLOCK, LFC.id("halophyte"));
    private static final TagKey<Block> HALOPHYTE_GROUND = TagKey.create(Registries.BLOCK, LFC.id("halophyte_plantable_on"));
    private static final EnumProperty<GroundFluidBlock.Content> FRESH = EnumProperty.create("fluid", GroundFluidBlock.Content.class,
        c -> c == GroundFluidBlock.Content.EMPTY || c.fresh());
    private static final EnumProperty<GroundFluidBlock.Content> SALT = EnumProperty.create("fluid", GroundFluidBlock.Content.class,
        c -> c == GroundFluidBlock.Content.EMPTY || c == GroundFluidBlock.Content.SALT_WATER);
    enum Part implements StringRepresentable { UPPER, LOWER; @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); } }
    private static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    private interface SaltMarker {}
    private interface GrassMarker {}
    private interface TallMarker {}

    static void register()
    {
        for (String name : new String[]{"coontail", "eel_grass"}) LFC.block("plant/" + name, p -> new FreshGrass(Vegetation.xz(p)));
        for (String name : new String[]{"manatee_grass", "star_grass", "turtle_grass"}) LFC.block("plant/" + name, p -> new SaltGrass(Vegetation.xz(p)));
        for (String name : new String[]{"gutweed", "laminaria"}) LFC.block("plant/" + name, p -> new SaltPlant(Vegetation.xz(p)));
        for (String name : new String[]{"badderlocks", "cordgrass", "sea_lavender"}) LFC.block("plant/" + name, SaltTall::new);
    }

    private static EnumProperty<GroundFluidBlock.Content> fluid(BlockState state) { return state.hasProperty(SALT) ? SALT : FRESH; }
    private static GroundFluidBlock.Content content(BlockState state, FluidState fluid)
    {
        final GroundFluidBlock.Content value = GroundFluidBlock.Content.of(fluid);
        if (value == null) return null;
        return fluid(state) == SALT ? value == GroundFluidBlock.Content.EMPTY || value == GroundFluidBlock.Content.SALT_WATER ? value : null
            : value == GroundFluidBlock.Content.EMPTY || value.fresh() ? value : null;
    }

    private static class Water extends Block implements LiquidBlockContainer, BucketPickup
    {
        Water(Properties p)
        {
            super(p.noCollision().noOcclusion().replaceable().strength(0).sound(BlockSoundSets.GRASS).pushReaction(PushReaction.POPPED).randomTicks());
            BlockState state = defaultBlockState().setValue(fluid(defaultBlockState()), GroundFluidBlock.Content.EMPTY);
            if (this instanceof GrassMarker) state = state.setValue(BlockStateProperties.AGE_3, 0);
            if (this instanceof TallMarker) state = state.setValue(PART, Part.LOWER);
            registerDefaultState(state);
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b)
        {
            b.add(this instanceof SaltMarker ? SALT : FRESH);
            if (this instanceof GrassMarker) b.add(BlockStateProperties.AGE_3);
            if (this instanceof TallMarker) b.add(PART);
        }
        @Override protected FluidState getFluidState(BlockState state) { return state.getValue(fluid(state)).state(); }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
        {
            final int height = this instanceof TallMarker && state.getValue(PART) == Part.UPPER ? 8
                : this instanceof GrassMarker ? switch (state.getValue(BlockStateProperties.AGE_3)) { case 0 -> 4; case 1 -> 8; case 2 -> 12; default -> 16; } : 16;
            return box(2,0,2,14,height,14);
        }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            if (this instanceof TallMarker && state.getValue(PART) == Part.UPPER)
            {
                final BlockState below = level.getBlockState(pos.below());
                return below.is(this) && below.getValue(PART) == Part.LOWER;
            }
            if (state.getValue(fluid(state)) == GroundFluidBlock.Content.EMPTY) return false;
            final BlockState ground = level.getBlockState(pos.below());
            return state.is(HALOPHYTE) ? ground.is(HALOPHYTE_GROUND) : ground.is(SEA_GROUND);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            final BlockPos pos = context.getClickedPos();
            final BlockState state = defaultBlockState();
            final var at = content(state, context.getLevel().getFluidState(pos));
            if (at == null) return null;
            if (this instanceof TallMarker && (pos.getY() >= context.getLevel().getMaxY()
                || !context.getLevel().getBlockState(pos.above()).canBeReplaced(context)
                || content(state, context.getLevel().getFluidState(pos.above())) == null)) return null;
            return state.setValue(fluid(state), at);
        }
        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity entity, ItemStack stack)
        {
            if (!(this instanceof TallMarker)) return;
            final var upper = content(state, level.getFluidState(pos.above()));
            if (upper == null) { level.destroyBlock(pos, true); return; }
            level.setBlockAndUpdate(pos.above(), defaultBlockState().setValue(PART, Part.UPPER).setValue(fluid(state), upper));
        }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            final FluidState water = state.getFluidState();
            if (!water.isEmpty()) ticks.scheduleTick(pos, water.getType(), water.getType().getTickDelay(level));
            if (this instanceof TallMarker && direction == (state.getValue(PART) == Part.LOWER ? Direction.UP : Direction.DOWN)
                && (!neighbor.is(this) || neighbor.getValue(PART) == state.getValue(PART))) return water.createLegacyBlock();
            return direction == Direction.DOWN && !state.canSurvive(level,pos) ? water.createLegacyBlock() : state;
        }
        @Override public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState water)
        { final var c = content(state, water); return state.getValue(fluid(state)) == GroundFluidBlock.Content.EMPTY && c != null && c != GroundFluidBlock.Content.EMPTY; }
        @Override public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState water)
        {
            if (!canPlaceLiquid(null,level,pos,state,water)) return false;
            if (!level.isClientSide()) { level.setBlock(pos,state.setValue(fluid(state),content(state,water)),UPDATE_ALL); level.scheduleTick(pos,water.getType(),water.getType().getTickDelay(level)); }
            return true;
        }
        @Override public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
        {
            final var current = state.getValue(fluid(state)); if (current == GroundFluidBlock.Content.EMPTY) return ItemStack.EMPTY;
            level.setBlock(pos,state.setValue(fluid(state),GroundFluidBlock.Content.EMPTY),UPDATE_ALL); return current.bucket();
        }
        @Override public Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (this instanceof GrassMarker && random.nextDouble() < .04 && state.getValue(BlockStateProperties.AGE_3) < 3)
                level.setBlockAndUpdate(pos,state.setValue(BlockStateProperties.AGE_3,state.getValue(BlockStateProperties.AGE_3)+1));
            if (this instanceof TallMarker && PlantRegrowth.canSpread(level,pos,random) && state.getValue(PART) == Part.LOWER)
            {
                BlockPos target=pos.offset(random.nextInt(5)-2,0,random.nextInt(5)-2);
                if(target.equals(pos))target=pos.relative(Direction.Plane.HORIZONTAL.getRandomDirection(random));
                final BlockState old=level.getBlockState(target), above=level.getBlockState(target.above());
                final GroundFluidBlock.Content a=content(state,old.getFluidState()), b=content(state,above.getFluidState());
                if (a!=null && a!=GroundFluidBlock.Content.EMPTY && b!=null && KelpColumns.emptyFluid(old)
                    && (above.isAir() || KelpColumns.emptyFluid(above)) && state.setValue(fluid(state),a).canSurvive(level,target)
                    && PlantRegrowth.densityAllows(level,target,2,4))
                {
                    level.setBlock(target,state.setValue(PART,Part.LOWER).setValue(fluid(state),a),2);
                    level.setBlock(target.above(),state.setValue(PART,Part.UPPER).setValue(fluid(state),b),2);
                }
            }
        }
    }
    private static final class FreshGrass extends Water implements GrassMarker { FreshGrass(Properties p) { super(p); } }
    private static final class SaltGrass extends Water implements SaltMarker, GrassMarker { SaltGrass(Properties p) { super(p); } }
    private static final class SaltPlant extends Water implements SaltMarker { SaltPlant(Properties p) { super(p); } }
    private static final class SaltTall extends Water implements SaltMarker, TallMarker { SaltTall(Properties p) { super(p); } }

}

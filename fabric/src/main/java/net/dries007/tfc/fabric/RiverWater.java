/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.references.ItemIds;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.WaterFluid;
import net.minecraft.world.phys.Vec3;

import net.dries007.tfc.fabric.world.river.Flow;

public final class RiverWater
{
    public static final EnumProperty<Flow> FLOW = EnumProperty.create("flow", Flow.class);
    public static Fluid RIVER, SALT, FLOWING_SALT;
    public static Block RIVER_BLOCK, SALT_BLOCK;

    public static void register()
    {
        RIVER = Registry.register(BuiltInRegistries.FLUID, LFC.id("river_water"), new RiverFluid(properties(ItemIds.WATER_BUCKET)));
        final ResourceKey<net.minecraft.world.item.Item> bucket = ResourceKey.create(Registries.ITEM, LFC.id("bucket/salt_water"));
        SALT = Registry.register(BuiltInRegistries.FLUID, LFC.id("salt_water"), new SaltFluid(properties(bucket)));
        FLOWING_SALT = Registry.register(BuiltInRegistries.FLUID, LFC.id("flowing_salt_water"), new SaltFluid(properties(bucket)));
        RIVER_BLOCK = LFC.blockOnly("fluid/river_water", p -> new RiverBlock(blockProperties("fluid/river_water")));
        SALT_BLOCK = LFC.blockOnly("fluid/salt_water", p -> new LiquidBlock((SaltFluid) SALT, blockProperties("fluid/salt_water")));
        LFC.item("bucket/salt_water", p -> new BucketItem(SALT, p.stacksTo(1).craftRemainder(Items.BUCKET)));
    }

    private static Fluid.Properties properties(ResourceKey<net.minecraft.world.item.Item> bucket)
    {
        return Fluid.Properties.of().bucketItem(bucket).soundEvent(SoundEvents.BUCKET_FILL)
            .dripParticle(ParticleTypes.DRIPPING_WATER).explosionResistance(100f).drag(0.8f)
            .fogType(FogType.WATER).useCameraPositionForFogDetection().fallDistanceMultiplier(0f)
            .dripstoneTransferProbability(0.17578125d).pathfindable()
            .supportsBoats().allowSprintingIn().canDrownIn().allowMovingDown().itemEntityMovementMultiplier(0.8d);
    }

    private static BlockBehaviour.Properties blockProperties(String path)
    {
        return BlockBehaviour.Properties.ofFullCopy(Blocks.WATER)
            .setId(ResourceKey.create(Registries.BLOCK, LFC.id(path))).noLootTable();
    }

    private static final class RiverBlock extends LiquidBlock
    {
        RiverBlock(BlockBehaviour.Properties properties)
        {
            super((RiverFluid) RIVER, properties);
            registerDefaultState(defaultBlockState().setValue(LEVEL, 0).setValue(FLOW, Flow.NONE));
        }

        @Override
        public void animateTick(BlockState state, net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos, net.minecraft.util.RandomSource random)
        {
            super.animateTick(state, level, pos, random);
            if (ParticlesClient.fancy() && random.nextInt(34) == 0 && level.getBlockState(pos.above()).isAir())
                for (int i = 0; i < 3; i++)
                    level.addParticle(Particles.WATER_FLOW, pos.getX() + random.nextFloat(), pos.getY() + 0.875, pos.getZ() + random.nextFloat(), 0, 0, 0);
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
        {
            super.createBlockStateDefinition(builder.add(FLOW));
        }

        @Override
        protected FluidState getFluidState(BlockState state)
        {
            return RIVER.defaultFluidState().setValue(FLOW, state.getValue(FLOW));
        }
    }

    private static final class RiverFluid extends WaterFluid
    {
        RiverFluid(Fluid.Properties properties) { super(properties); }

        @Override
        protected void createFluidStateDefinition(StateDefinition.Builder<Fluid, FluidState> builder)
        {
            super.createFluidStateDefinition(builder.add(FLOW));
        }

        @Override
        public BlockState createLegacyBlock(FluidState state)
        {
            if (!state.isSource()) return Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, getLegacyLevel(state));
            return RIVER_BLOCK.defaultBlockState().setValue(FLOW, state.getValue(FLOW));
        }

        @Override
        public float getHeight(FluidState state, BlockGetter level, BlockPos pos)
        {
            return level.getFluidState(pos.above()).is(FluidTags.WATER) ? 1f : getOwnHeight(state);
        }

        @Override
        public Vec3 getFlow(BlockGetter level, BlockPos pos, FluidState state)
        {
            final Flow flow = state.getValue(FLOW);
            Vec3 vector = flow == Flow.NONE ? Vec3.ZERO : flow.getVector();
            if (state.isFalling())
            {
                final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
                for (Direction direction : Direction.Plane.HORIZONTAL)
                {
                    cursor.setWithOffset(pos, direction);
                    if (isSolidFace(level, cursor, direction) || isSolidFace(level, cursor.above(), direction))
                    {
                        vector = vector.normalize().add(0, -6, 0);
                        break;
                    }
                }
            }
            return vector.normalize();
        }

        @Override
        protected FluidState getNewLiquid(ServerLevel level, BlockPos pos, BlockState block)
        {
            final FluidState next = super.getNewLiquid(level, pos, block);
            if (!next.isSource() || next.getType() != this) return next;
            final Flow flow = Flow.lerp(adjacent(level, pos, Direction.NORTH), adjacent(level, pos, Direction.EAST),
                adjacent(level, pos, Direction.WEST), adjacent(level, pos, Direction.SOUTH), 0.5f, 0.5f);
            return flow == Flow.NONE ? Fluids.WATER.getSource() : next.setValue(FLOW, flow);
        }

        private static Flow adjacent(BlockGetter level, BlockPos pos, Direction direction)
        {
            final FluidState state = level.getFluidState(pos.relative(direction));
            return state.hasProperty(FLOW) ? state.getValue(FLOW) : Flow.NONE;
        }
    }

    private static final class SaltFluid extends WaterFluid
    {
        SaltFluid(Fluid.Properties properties) { super(properties); }

        @Override
        public BlockState createLegacyBlock(FluidState state)
        {
            return SALT_BLOCK.defaultBlockState().setValue(LiquidBlock.LEVEL, getLegacyLevel(state));
        }
    }
}

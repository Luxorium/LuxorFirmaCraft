/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;

class StoneSlide extends Block
{
    private static SoundEvent slide;
    static SoundEvent rockSmash;
    static SoundEvent rockSlideLong;
    static SoundEvent rockSlideFake;
    static SoundEvent rockSlideShort;
    private static final TagKey<Block> SUPPORTS = TagKey.create(Registries.BLOCK, LFC.id("supports_landslide"));

    static void registerSounds()
    {
        for (String key : new String[]{"dirt_slide_short", "rock_slide_long", "rock_slide_long_fake", "rock_slide_short", "rock_smash"})
        {
            final var id = LFC.id("random." + key);
            final SoundEvent event = Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
            if (key.equals("dirt_slide_short")) slide = event;
            if (key.equals("rock_smash")) rockSmash = event;
            if (key.equals("rock_slide_long")) rockSlideLong = event;
            if (key.equals("rock_slide_long_fake")) rockSlideFake = event;
            if (key.equals("rock_slide_short")) rockSlideShort = event;
        }
    }

    StoneSlide(Properties properties)
    {
        super(properties);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved)
    {
        if (level instanceof ServerLevel server && old.getBlock() != this)
        {
            server.scheduleTick(pos, this, 2);
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, Orientation orientation, boolean moved)
    {
        if (level instanceof ServerLevel server)
        {
            server.scheduleTick(pos, this, 2);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        trySlide(level, pos, state, random);
    }

    static void trySlide(ServerLevel level, BlockPos pos, BlockState state, RandomSource random)
    {
        if (!StoneConfig.get().landslides() || !level.isInsideBuildHeight(pos.below()) || !level.isLoaded(pos)) return;
        // A support or lateral exit might be in an unloaded neighbor. Defer the
        // check without forcing that chunk in, including for direct callers.
        if (!StonePhysics.isAreaLoaded(level,pos))
        {
            if(state.getBlock() instanceof StoneSlide) level.scheduleTick(pos,state.getBlock(),20);
            else SoilLandslides.defer(level,pos);
            return;
        }
        if (!level.isLoaded(pos.below()) || !level.isLoaded(pos.above()) || StonePhysics.isSupported(level, pos)) return;
        final StoneRecipe recipe = StoneRecipe.find(level, StoneRecipe.Kind.LANDSLIDE, state, null);
        final BlockState fallingState = recipe == null ? state : recipe.result().orElse(state);
        if (fallingState.isAir()) return;
        BlockPos destination = pos;
        if (!StoneFalling.canFallThrough(level, pos.below(), level.getBlockState(pos.below()), Direction.DOWN, state))
        {
            final BlockState above = level.getBlockState(pos.above());
            if (above.isFaceSturdy(level, pos.above(), Direction.DOWN) || above.is(SUPPORTS)) return;
            int supports = 0;
            int exits = 0;
            for (Direction side : Direction.Plane.HORIZONTAL)
            {
                final BlockPos adjacent = pos.relative(side);
                if (!level.isLoaded(adjacent) || !level.isLoaded(adjacent.below())) return;
                final BlockState neighbor = level.getBlockState(adjacent);
                if (neighbor.isFaceSturdy(level, adjacent, side.getOpposite()) || neighbor.is(SUPPORTS))
                {
                    if (++supports >= 2) return;
                }
                else if (StoneFalling.canFallThrough(level, adjacent, neighbor, side, state)
                    && StoneFalling.canFallThrough(level, adjacent.below(), level.getBlockState(adjacent.below()), Direction.DOWN, state))
                {
                    if (random.nextInt(++exits) == 0) destination = adjacent;
                }
            }
            if (exits == 0) return;
        }
        if (level.getBlockState(pos) != state) return;
        if (!destination.equals(pos))
        {
            final BlockState destinationState = level.getBlockState(destination);
            if (!StoneFalling.isAirOrEmptyFluid(destinationState) && !level.destroyBlock(destination, true)) return;
            // If a datapack makes a container slide without changing its block,
            // move its saved data along with it and suppress removal-time drops.
            var entity=level.getBlockEntity(pos);
            var data=entity!=null && state.is(fallingState.getBlock()) && fallingState.hasBlockEntity()
                ? entity.saveWithoutMetadata(level.registryAccess()) : null;
            int removalFlags=Block.UPDATE_ALL | (data!=null ? Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS : 0);
            if (level.getBlockState(pos) != state || !level.setBlock(pos,state.getFluidState().createLegacyBlock(),removalFlags)) return;
            if (!level.setBlock(destination, fallingState, TFCConfig.SERVER.farmlandMakesTheBestRaceTracks.get() ? Block.UPDATE_ALL : Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE))
            {
                if (level.getBlockState(pos)==state.getFluidState().createLegacyBlock() && level.setBlock(pos,state,Block.UPDATE_ALL)) restoreData(level,pos,data);
                return;
            }
            restoreData(level,destination,data);
        }
        else if (fallingState != state && !level.setBlock(pos, fallingState, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) return;
        if (level.getBlockState(destination) != fallingState) return;
        level.playSound(null, pos, slide, SoundSource.BLOCKS, 0.4f, 1.0f);
        if (!StoneFalling.spawn(level, destination, fallingState, 0.8f, 10, true))
        {
            if (destination.equals(pos) && level.getBlockState(pos) == fallingState) level.setBlockAndUpdate(pos, state);
            else if (!destination.equals(pos) && level.getBlockState(pos)==state.getFluidState().createLegacyBlock())
            {
                var entity=level.getBlockEntity(destination);
                var data=entity!=null && state.is(fallingState.getBlock()) ? entity.saveWithoutMetadata(level.registryAccess()) : null;
                if (level.getBlockState(destination) == fallingState)
                    level.setBlock(destination,fallingState.getFluidState().createLegacyBlock(),Block.UPDATE_ALL | (data!=null ? Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS : 0));
                if(level.setBlockAndUpdate(pos, state)) restoreData(level,pos,data);
            }
        }
    }
    private static void restoreData(ServerLevel level,BlockPos pos,net.minecraft.nbt.CompoundTag data)
    {
        if(data==null) return;
        var entity=level.getBlockEntity(pos);
        if(entity!=null)
        {
            entity.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,level.registryAccess(),data));
            entity.setChanged();
        }
    }

}

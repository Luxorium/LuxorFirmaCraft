/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class CropDead extends Block implements CropFreshWater
{
    private static final net.minecraft.tags.TagKey<Block> BUSH_GROUND = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, LFC.id("bush_plantable_on"));
    private static final net.minecraft.tags.TagKey<Block> SEA_GROUND = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, LFC.id("sea_bush_plantable_on"));
    private static final net.minecraft.tags.TagKey<Block> FARMLAND = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, LFC.id("farmlands"));
    final Crops.Definition def;
    CropDead(Properties p, Crops.Definition def)
    {
        super(Crops.properties(p)); this.def = def;
        BlockState state = defaultBlockState().setValue(CropState.MATURE, false);
        if (def.tall()) state = state.setValue(CropState.PART, WildCropSeason.Part.BOTTOM);
        // 1.21.1 dead climbing crops default to a support. Live crops copy their actual stick state on death.
        if (def.stick()) state = state.setValue(CropState.STICK, true);
        if (def.flooded()) state = state.setValue(CropState.FLUID, CropState.Fluid.EMPTY);
        registerDefaultState(state);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b)
    {
        final var def = Crops.BUILD.get(); b.add(CropState.MATURE);
        if (def.tall()) b.add(CropState.PART);
        if (def.stick()) b.add(CropState.STICK);
        if (def.flooded()) b.add(CropState.FLUID);
    }
    @Override protected FluidState getFluidState(BlockState state)
    { return state.hasProperty(CropState.FLUID) && state.getValue(CropState.FLUID) == CropState.Fluid.WATER ? Fluids.WATER.getSource() : Fluids.EMPTY.defaultFluidState(); }
    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        final BlockState below = level.getBlockState(pos.below());
        if (def.tall())
            return state.getValue(CropState.PART) == WildCropSeason.Part.TOP
                ? below.is(this) && below.getValue(CropState.PART) == WildCropSeason.Part.BOTTOM : below.is(FARMLAND);
        return below.is(BUSH_GROUND) || def.flooded() && below.is(SEA_GROUND);
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side, BlockPos other, BlockState neighbor, RandomSource random)
    {
        final FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        if (def.tall() && side == (state.getValue(CropState.PART) == WildCropSeason.Part.BOTTOM ? Direction.UP : Direction.DOWN)
            && (!neighbor.is(this) || neighbor.getValue(CropState.PART) == state.getValue(CropState.PART))) return Blocks.AIR.defaultBlockState();
        return !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : state;
    }
    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player)
    {
        if (def.tall() && state.getValue(CropState.PART) == WildCropSeason.Part.TOP) CropPlant.breakTop(level, pos, state, player);
        return super.playerWillDestroy(level, pos, state, player);
    }
    @Override public net.minecraft.world.item.ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData)
    { return new net.minecraft.world.item.ItemStack(LFC.item("seeds/" + def.name())); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    { return box(2, 0, 2, 14, def.tall() ? state.getValue(CropState.PART) == WildCropSeason.Part.BOTTOM ? 16 : 8 : state.getValue(CropState.MATURE) ? 16 : 4, 14); }
}

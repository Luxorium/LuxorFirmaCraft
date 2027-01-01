/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.GrowingPlantBodyBlock;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;

/** Source upward-growing fern, cycad, and reed columns. */
final class PlantColumns
{
    static Block.Properties properties(Block.Properties p, boolean solid)
    {
        p.mapColor(net.minecraft.world.level.material.MapColor.PLANT).dynamicShape().offsetType(net.minecraft.world.level.block.state.BlockBehaviour.OffsetType.XZ).noOcclusion().strength(0).randomTicks().sound(BlockSoundSets.WEEPING_VINES).pushReaction(PushReaction.POPPED);
        return solid ? p : p.noCollision();
    }
    private static boolean supported(LevelReader level, BlockPos pos, Block head, Block body)
    {
        final BlockPos below=pos.below(); final BlockState state=level.getBlockState(below);
        return state.is(head) || state.is(body) || state.is(BlockTags.LEAVES) || state.isFaceSturdy(level,below,Direction.UP);
    }
    static final class Head extends GrowingPlantHeadBlock
    {
        private final String name; private final int min, max;
        Head(Properties p, String name, boolean solid, int min, int max)
        {
            super(PlantColumns.properties(p,solid),Direction.UP,box(4,0,4,12,15,12),false,0.03);
            this.name=name; this.min=min; this.max=max;
        }
        @Override protected Block getBodyBlock() { return LFC.block("plant/"+name+"_plant"); }
        @Override protected int getBlocksToGrowWhenBonemealed(RandomSource random) { return 0; }
        @Override protected boolean canGrowInto(BlockState state) { return state.isAir(); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) { return supported(level,pos,this,getBodyBlock()); }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (state.getValue(AGE)<25 && random.nextDouble()<TFCConfig.SERVER.plantLongGrowthChance.get() && canGrowInto(level.getBlockState(pos.above())))
                level.setBlockAndUpdate(pos.above(),state.cycle(AGE));
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            BlockState state=super.getStateForPlacement(context);
            if(state==null || !state.is(this)) return state;
            BlockState below=context.getLevel().getBlockState(context.getClickedPos().below());
            int age=below.is(this) ? Math.min(25,below.getValue(AGE)+1) : 26-max+context.getLevel().getRandom().nextInt(max-min+1);
            return state.setValue(AGE,age);
        }
    }
    static final class Body extends GrowingPlantBodyBlock
    {
        private final String name;
        Body(Properties p, String name, boolean solid)
        {
            super(PlantColumns.properties(p,solid),Direction.UP,box(1,0,1,15,16,15),true); this.name=name;
        }
        @Override protected GrowingPlantHeadBlock getHeadBlock() { return (GrowingPlantHeadBlock)LFC.block("plant/"+name); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) { return supported(level,pos,getHeadBlock(),this); }
    }
}

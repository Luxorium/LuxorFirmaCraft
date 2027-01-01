/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BambooSaplingBlock;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BambooLeaves;

/** The original golden bamboo stalk/sapling pair, interoperating with vanilla bamboo tags. */
final class PlantBamboo
{
    private static final TagKey<Block> BAMBOO=TagKey.create(Registries.BLOCK,LFC.id("bamboo"));
    private static final TagKey<Block> SAPLING=TagKey.create(Registries.BLOCK,LFC.id("bamboo_sapling"));
    /** The properties vanilla gives its own bamboo, which TFC copies. */
    private static Block.Properties bamboo(Block.Properties p)
    {
        return p.forceSolidOn().randomTicks().instabreak().strength(1f).ignitedByLava().pushReaction(net.minecraft.world.level.material.PushReaction.POPPED)
            .offsetType(net.minecraft.world.level.block.state.BlockBehaviour.OffsetType.XZ);
    }
    private static Block stalk() { return LFC.block("plant/golden_bamboo"); }
    private static Block sapling() { return LFC.block("plant/golden_bamboo_sapling"); }
    static final class Stalk extends BambooStalkBlock
    {
        Stalk(Properties properties) { super(bamboo(properties).sound(net.minecraft.world.level.block.sounds.BlockSoundSets.BAMBOO).noOcclusion().dynamicShape().isRedstoneConductor((state,level,pos)->false)); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            BlockPos pos=context.getClickedPos();Level level=context.getLevel();
            if(!level.getFluidState(pos).isEmpty()) return null;
            BlockState below=level.getBlockState(pos.below());
            if(!below.is(BlockTags.SUPPORTS_BAMBOO)) return null;
            if(below.is(SAPLING)) return defaultBlockState().setValue(AGE,0);
            if(below.is(BAMBOO)) return defaultBlockState().setValue(AGE,below.getValue(AGE)>0?1:0);
            BlockState above=level.getBlockState(pos.above());
            return above.is(BAMBOO)?defaultBlockState().setValue(AGE,above.getValue(AGE)):sapling().defaultBlockState();
        }
        @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction dir,BlockPos neighborPos,BlockState neighbor,RandomSource random)
        {
            if(!state.canSurvive(level,pos)) ticks.scheduleTick(pos,this,1);
            if(dir==Direction.UP && neighbor.is(BAMBOO) && neighbor.getValue(AGE)>state.getValue(AGE)) return state.cycle(AGE);
            return super.updateShape(state,level,ticks,pos,dir,neighborPos,neighbor,random);
        }
        @Override protected void growBamboo(BlockState state,Level level,BlockPos pos,RandomSource random,int age)
        {
            BlockState below=level.getBlockState(pos.below()),below2=level.getBlockState(pos.below(2));BambooLeaves leaves=BambooLeaves.NONE;
            if(age>=1)
            {
                if(below.is(BAMBOO) && below.getValue(LEAVES)!=BambooLeaves.NONE)
                {
                    leaves=BambooLeaves.LARGE;
                    if(below2.is(BAMBOO)) { level.setBlock(pos.below(),below.setValue(LEAVES,BambooLeaves.SMALL),3);level.setBlock(pos.below(2),below2.setValue(LEAVES,BambooLeaves.NONE),3); }
                }
                else leaves=BambooLeaves.SMALL;
            }
            int newAge=state.getValue(AGE)!=1 && !below2.is(BAMBOO)?0:1;
            int newStage=(age<11 || !(random.nextFloat()<.25f)) && age!=15 ? 0 : 1;
            level.setBlock(pos.above(),defaultBlockState().setValue(AGE,newAge).setValue(LEAVES,leaves).setValue(STAGE,newStage),3);
        }
        @Override protected int getHeightAboveUpToMax(BlockGetter level,BlockPos pos) { int i=0;while(i<16 && level.getBlockState(pos.above(i+1)).is(BAMBOO))i++;return i; }
        @Override protected int getHeightBelowUpToMax(BlockGetter level,BlockPos pos) { int i=0;while(i<16 && level.getBlockState(pos.below(i+1)).is(BAMBOO))i++;return i; }
    }
    static final class Sapling extends BambooSaplingBlock
    {
        Sapling(Properties p) { super(bamboo(p).sound(net.minecraft.world.level.block.sounds.BlockSoundSets.BAMBOO_SAPLING).noCollision()); }
        @Override protected void growBamboo(Level level,BlockPos pos) { level.setBlockAndUpdate(pos.above(),stalk().defaultBlockState().setValue(BambooStalkBlock.LEAVES,BambooLeaves.SMALL)); }
        @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction dir,BlockPos neighborPos,BlockState neighbor,RandomSource random)
        {
            if(!state.canSurvive(level,pos)) return Blocks.AIR.defaultBlockState();
            if(dir==Direction.UP && neighbor.is(stalk())) return stalk().defaultBlockState();
            return super.updateShape(state,level,ticks,pos,dir,neighborPos,neighbor,random);
        }
        @Override protected ItemStack getCloneItemStack(LevelReader level,BlockPos pos,BlockState state,boolean includeData) { return new ItemStack(stalk()); }
        @Override public boolean isBonemealSuccess(Level level,RandomSource random,BlockPos pos,BlockState state,BonemealSource source) { return false; }
    }
}

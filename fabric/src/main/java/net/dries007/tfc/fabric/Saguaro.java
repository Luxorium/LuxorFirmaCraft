/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** Direction-connected saguaro, growth tip, branching, and flower. */
final class Saguaro
{
    private static final TagKey<Block> DRY=TagKey.create(Registries.BLOCK,LFC.id("dry_plant_plantable_on"));
    static final BooleanProperty GROWS=BooleanProperty.create("grows_branches");
    static class Body extends PipeBlock
    {
        Body(Properties p){super(.3125f,p.noOcclusion().strength(.25f).sound(BlockSoundSets.WOOL).pushReaction(net.minecraft.world.level.material.PushReaction.POPPED).randomTicks());
            BlockState state=defaultBlockState();for(Direction d:Direction.values())state=state.setValue(PROPERTY_BY_DIRECTION.get(d),false);
            if(this instanceof Head)state=state.setValue(GROWS,true);registerDefaultState(state);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b)
        {for(Direction d:Direction.values())b.add(PROPERTY_BY_DIRECTION.get(d));if(this instanceof Head)b.add(GROWS);}
        private boolean down(BlockState state){return state.is(DRY)||state.getBlock() instanceof Body;}
        private boolean up(BlockState state){return state.getBlock() instanceof Body||state.getBlock() instanceof WildPlant;}
        private boolean side(BlockState state){return state.getBlock() instanceof Body;}
        @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos)
        {
            for(Direction d:Direction.Plane.HORIZONTAL)
            {
                BlockPos adjacent=pos.relative(d);
                if(side(level.getBlockState(adjacent)) && (down(level.getBlockState(adjacent.below())) || side(level.getBlockState(adjacent.relative(d)))))return true;
            }
            return down(level.getBlockState(pos.below()));
        }
        BlockState at(BlockGetter level,BlockPos pos)
        {
            BlockState state=defaultBlockState();
            for(Direction d:Direction.values())
            {BlockState n=level.getBlockState(pos.relative(d));state=state.setValue(PROPERTY_BY_DIRECTION.get(d),d==Direction.DOWN?down(n):d==Direction.UP?up(n):side(n));}
            return state;
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context){return at(context.getLevel(),context.getClickedPos());}
        @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction dir,BlockPos other,BlockState neighbor,RandomSource random)
        {
            if(!state.canSurvive(level,pos)){ticks.scheduleTick(pos,this,1);return state;}
            return state.setValue(PROPERTY_BY_DIRECTION.get(dir),dir==Direction.DOWN?down(neighbor):dir==Direction.UP?up(neighbor):side(neighbor));
        }
        @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random){if(!state.canSurvive(level,pos))level.destroyBlock(pos,true);}
        @Override protected void entityInside(BlockState state,Level level,BlockPos pos,Entity entity,InsideBlockEffectApplier effects,boolean moving)
        {if(level instanceof ServerLevel server)entity.hurtServer(server,entity.damageSources().cactus(),1f);}
        @Override protected boolean isPathfindable(BlockState state,net.minecraft.world.level.pathfinder.PathComputationType type){return false;}
        private static BlockState transform(BlockState state,java.util.function.UnaryOperator<Direction> transform)
        {BlockState out=state;for(Direction d:Direction.values())out=out.setValue(PROPERTY_BY_DIRECTION.get(transform.apply(d)),state.getValue(PROPERTY_BY_DIRECTION.get(d)));return out;}
        @Override protected BlockState rotate(BlockState state,Rotation rotation){return transform(state,rotation::rotate);}
        @Override protected BlockState mirror(BlockState state,Mirror mirror){return transform(state,mirror::mirror);}
    }
    static final class Head extends Body
    {
        Head(Properties p){super(p);}
        @Override protected void randomTick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
        {if(random.nextFloat()<.04f)grow(level,pos,state);}
        private static Block body(){return LFC.block("plant/saguaro_plant");}
        private static void fruit(LevelAccessor level,BlockPos pos)
        {if(level.getBlockState(pos).canBeReplaced())level.setBlock(pos,LFC.block("plant/saguaro_fruit").defaultBlockState(),3);}
        private static BlockState bodyFrom(BlockState state)
        {BlockState out=body().defaultBlockState();for(Direction d:Direction.values())out=out.setValue(PROPERTY_BY_DIRECTION.get(d),state.getValue(PROPERTY_BY_DIRECTION.get(d)));return out;}
        private boolean canGrow(LevelAccessor level,BlockPos pos,Direction direction)
        {
            if(!level.getBlockState(pos).isAir())return false;
            for(Direction d:Direction.values())
            {
                BlockPos n=pos.relative(d);
                if(!level.hasChunksAt(n.offset(-1,-1,-1),n.offset(1,1,1))||d==direction.getOpposite())continue;
                if(level.getBlockState(n).getBlock() instanceof Body)return false;
            }
            return true;
        }
        void grow(LevelAccessor level,BlockPos pos,BlockState state)
        {
            if(level.getBlockState(pos.above()).getBlock() instanceof Body){level.setBlock(pos,bodyFrom(state),3);return;}
            RandomSource random=level.getRandom();
            if(state.getValue(GROWS)||random.nextFloat()<.1f)
            {if(level.getBlockState(pos.below(7)).getBlock() instanceof Body){level.setBlock(pos,bodyFrom(state),3);fruit(level,pos.above());return;}}
            else if(level.getBlockState(pos.below(3)).getBlock() instanceof Body||random.nextFloat()<.5f)
            {level.setBlock(pos,bodyFrom(state),3);fruit(level,pos.above());return;}
            if(!level.getBlockState(pos.above()).canBeReplaced())return;
            Direction dir=Direction.Plane.HORIZONTAL.getRandomDirection(random);BlockPos.MutableBlockPos cursor=pos.mutable();
            boolean branch=random.nextFloat()<.7f && state.getValue(GROWS);
            if(branch)
            {
                cursor.move(Direction.DOWN);if(!(level.getBlockState(cursor).getBlock() instanceof Body))branch=false;
                cursor.setWithOffset(pos,dir);for(int i=0;i<2;i++){cursor.move(Direction.DOWN);if(level.getBlockState(cursor).getBlock() instanceof Body)branch=false;}
                cursor.setWithOffset(pos,dir);for(int i=0;i<3;i++){cursor.move(Direction.UP);if(level.getBlockState(cursor).getBlock() instanceof Body)branch=false;}
            }
            cursor.setWithOffset(pos,0,1,0);level.setBlock(cursor,at(level,cursor).setValue(GROWS,state.getValue(GROWS)),3);
            cursor.move(Direction.DOWN);BlockState below=level.getBlockState(cursor);if(below.is(this))level.setBlock(cursor,bodyFrom(below),3);
            cursor.move(Direction.UP);
            if(branch && canGrow(level,cursor.move(dir),dir) && canGrow(level,cursor.move(dir),dir) && canGrow(level,cursor.move(Direction.UP),Direction.UP))
            {
                cursor.setWithOffset(pos,dir);level.setBlock(cursor,((Body)body()).at(level,cursor),3);
                cursor.move(dir);level.setBlock(cursor,at(level,cursor).setValue(GROWS,false).setValue(UP,true),3);
            }
        }
        boolean growRecursively(LevelAccessor level,BlockPos pos,BlockState state,int height)
        {
            if(!(state.getBlock() instanceof Body)||!canGrow(level,pos,Direction.UP)||!canGrow(level,pos.above(),Direction.UP))return false;
            BlockState body=body().defaultBlockState();BlockPos.MutableBlockPos cursor=pos.mutable();RandomSource random=level.getRandom();Set<Direction> used=new HashSet<>();
            for(int i=0;i<height;i++)
            {
                BlockState placed=body.setValue(DOWN,true).setValue(UP,true);cursor.setWithOffset(pos,0,i,0);
                if(i==height-1)fruit(level,cursor.above());
                if(!canGrow(level,cursor,Direction.UP))return true;
                level.setBlock(cursor,placed,3);
                if(state.getValue(GROWS)&&i>2&&random.nextFloat()<.6f&&i<height-1)
                {
                    Direction dir=Direction.Plane.HORIZONTAL.getRandomDirection(random);
                    if(!used.contains(dir)&&canGrow(level,cursor.move(dir),dir)&&canGrow(level,cursor.move(dir),dir)&&canGrow(level,cursor.move(Direction.UP),Direction.UP))
                    {
                        used.add(dir);cursor.setWithOffset(pos,dir).move(0,i,0);
                        level.setBlock(cursor,body.setValue(PROPERTY_BY_DIRECTION.get(dir),true).setValue(PROPERTY_BY_DIRECTION.get(dir.getOpposite()),true),3);
                        cursor.move(dir);BlockState tip=state.setValue(GROWS,false).setValue(PROPERTY_BY_DIRECTION.get(dir.getOpposite()),true).setValue(UP,true);
                        level.setBlock(cursor,tip,3);cursor.move(Direction.UP);growRecursively(level,cursor.immutable(),tip,3);
                        cursor.setWithOffset(pos,0,i,0);level.setBlock(cursor,placed.setValue(PROPERTY_BY_DIRECTION.get(dir),true),3);
                    }
                }
            }
            return true;
        }
    }
    static final class Fruit extends WildPlant
    {
        Fruit(Properties p){super(p.replaceable().sound(BlockSoundSets.CROP),null);}
        @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos){return level.getBlockState(pos.below()).getBlock() instanceof Body;}
    }
}

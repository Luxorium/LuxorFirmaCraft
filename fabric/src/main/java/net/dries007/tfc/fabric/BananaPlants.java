/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import net.dries007.tfc.fabric.config.TFCConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Banana sapling, fruiting stalk, and dead stalk with independent saved states. */
final class BananaPlants
{
    private static final TagKey<Block> GROUND=TagKey.create(Registries.BLOCK,LFC.id("bush_plantable_on"));
    static long saplingTicks()
    {
        return TFCConfig.SERVER.fruitSaplingTicks("banana");
    }
    private static Block living(){return LFC.block("plant/banana_plant");}
    private static Block dead(){return LFC.block("plant/dead_banana_plant");}
    private static boolean ground(LevelReader level,BlockPos pos){return level.getBlockState(pos.below()).is(GROUND);}
    private static void killBelow(ServerLevel level,BlockPos above)
    {
        BlockPos.MutableBlockPos cursor=above.below().mutable();
        while(level.getBlockState(cursor).is(living()))
        {
            BlockState old=level.getBlockState(cursor);level.setBlockAndUpdate(cursor,dead().defaultBlockState().setValue(BerryPlants.STAGE,old.getValue(BerryPlants.STAGE)));
            cursor.move(Direction.DOWN);
        }
    }
    static final class Sapling extends Block implements EntityBlock
    {
        Sapling(Properties p){super(p.noCollision().noOcclusion().strength(0).sound(BlockSoundSets.GRASS).randomTicks());}
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new BerryData(BerryPlants.branchType,pos,state);}
        @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos){return ground(level,pos);}
        @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity entity,ItemStack stack)
        {if(level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof BerryData data){data.tick=data.picked=CalendarSystem.playerTicks(server);data.stem=pos;data.setChanged();}}
        @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction dir,BlockPos other,BlockState neighbor,RandomSource random)
        {if(!state.canSurvive(level,pos))ticks.scheduleTick(pos,this,1);return state;}
        @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random){if(!state.canSurvive(level,pos))level.destroyBlock(pos,true);else randomTick(state,level,pos,random);}
        @Override protected void randomTick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
        {
            if(!(level.getBlockEntity(pos) instanceof BerryData data) || CalendarSystem.playerTicks(level)-data.tick<=saplingTicks()
                || BerryPlants.season("banana",level,pos)==BerryPlants.Life.DORMANT)return;
            if(!BerryClimate.suitable(level,"banana",true,data.stem,data.stem.below())) {level.setBlockAndUpdate(pos,LFC.block("plant/dead_bush").defaultBlockState());return;}
            long remaining=CalendarSystem.playerTicks(level)-data.tick-saplingTicks();
            level.setBlockAndUpdate(pos,living().defaultBlockState().setValue(BerryPlants.STAGE,1).setValue(BerryPlants.LIFE,BerryPlants.Life.HEALTHY));
            if(level.getBlockEntity(pos) instanceof BerryData next){next.stem=pos;next.tick=CalendarSystem.playerTicks(level)-remaining;next.setChanged();}
            level.scheduleTick(pos,living(),20);
        }
    }
    static final class Plant extends Block implements EntityBlock
    {
        Plant(Properties p){super(p.noOcclusion().forceSolidOn().strength(.5f).sound(BlockSoundSets.GRASS).randomTicks());registerDefaultState(defaultBlockState().setValue(BerryPlants.LIFE,BerryPlants.Life.DORMANT).setValue(BerryPlants.STAGE,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(BerryPlants.LIFE,BerryPlants.STAGE);}
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new BerryData(BerryPlants.berryType,pos,state);}
        @Override public ItemStack getCloneItemStack(LevelReader level,BlockPos pos,BlockState state,boolean includeData){return new ItemStack(LFC.block("plant/banana_sapling"));}
        @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos){return ground(level,pos)||level.getBlockState(pos.below()).is(this);}
        @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction dir,BlockPos other,BlockState neighbor,RandomSource random)
        {if(!state.canSurvive(level,pos))ticks.scheduleTick(pos,this,1);return state;}
        @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context)
        {return switch(state.getValue(BerryPlants.STAGE)){case 0->box(4,0,4,12,16,12);case 1->box(5,0,5,11,16,11);default->box(2,0,2,14,6,14);};}
        @Override protected VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context)
        {return state.getValue(BerryPlants.STAGE)==2?Shapes.empty():getShape(state,level,pos,context);}
        @Override protected void randomTick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random){grow(state,level,pos,random);}
        @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
        {if(!state.canSurvive(level,pos))level.destroyBlock(pos,true);else grow(state,level,pos,random);}
        private void grow(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
        {
            if(!(level.getBlockEntity(pos) instanceof BerryData data))return;
            if(!BerryClimate.suitable(level,"banana",true,data.stem,data.stem.below()))
            {BlockPos top=pos;while(level.getBlockState(top).is(this))top=top.above();killBelow(level,top);return;}
            BlockState next=BerryPlants.cycle(state,level,pos,"banana",data);if(next!=state)level.setBlockAndUpdate(pos,next);
            if(next.getValue(BerryPlants.LIFE)==BerryPlants.Life.DORMANT || next.getValue(BerryPlants.STAGE)!=1)return;
            int cycles=BerryPlants.elapsedGrowthCycles("banana",level,pos,data);if(cycles<=0)return;
            data.tick=CalendarSystem.playerTicks(level);data.setChanged();BlockPos above=pos.above();
            if(!level.isEmptyBlock(above)||!level.canSeeSky(above))return;
            int height=1;while(height<6 && level.getBlockState(pos.below(height)).is(this))height++;
            if(height<random.nextIntBetweenInclusive(3,5))
            {
                BlockPos stem=data.stem;level.setBlockAndUpdate(above,next);level.setBlockAndUpdate(pos,next.setValue(BerryPlants.STAGE,0));
                if(level.getBlockEntity(above) instanceof BerryData child){child.stem=stem;child.tick=CalendarSystem.playerTicks(level)-(long)(cycles-2)*BerryPlants.growthTicks("banana");child.setChanged();}
                if(cycles>2)level.scheduleTick(above,this,1);
            }
            else level.setBlockAndUpdate(pos,next.setValue(BerryPlants.STAGE,2));
        }
        private InteractionResult pick(BlockState state,Level level,BlockPos pos,Player player)
        {
            if(state.getValue(BerryPlants.LIFE)!=BerryPlants.Life.FRUITING)return InteractionResult.PASS;
            if(level instanceof ServerLevel server)
            {
                float pitch=server.getRandom().nextFloat()+1f;
                level.playSound(null,pos,SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES,SoundSource.PLAYERS,1,pitch);
                player.getInventory().placeItemBackInInventory(new ItemStack(LFC.item("food/banana"),server.getRandom().nextIntBetweenInclusive(3,6)),net.minecraft.util.Prediction.SERVER_ONLY);
                level.setBlockAndUpdate(pos,dead().defaultBlockState().setValue(BerryPlants.STAGE,2));
                killBelow(server,pos);
            }
            return InteractionResult.SUCCESS;
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit){return pick(state,level,pos,player);}
        @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit){return pick(state,level,pos,player);}
        @Override protected void affectNeighborsAfterRemoval(BlockState state,ServerLevel level,BlockPos pos,boolean moved)
        {if(state.getValue(BerryPlants.STAGE)==2 && level.getBlockState(pos).isAir())killBelow(level,pos);}
    }
    static final class Dead extends Block implements EntityBlock
    {
        Dead(Properties p){super(p.noOcclusion().strength(.6f).sound(BlockSoundSets.SWEET_BERRY_BUSH));registerDefaultState(defaultBlockState().setValue(BerryPlants.STAGE,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(BerryPlants.STAGE);}
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new BerryTickCounter(pos,state);}
        @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos){return ground(level,pos)||level.getBlockState(pos.below()).is(this)||level.getBlockState(pos.below()).is(living());}
        @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){return switch(state.getValue(BerryPlants.STAGE)){case 0->box(4,0,4,12,16,12);case 1->box(5,0,5,11,16,11);default->box(2,0,2,14,6,14);};}
        @Override protected VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){return state.getValue(BerryPlants.STAGE)==2?Shapes.empty():getShape(state,level,pos,context);}
        @Override protected void randomTick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
        {if(random.nextInt(5)==0 && level.getBlockEntity(pos) instanceof BerryTickCounter counter && CalendarSystem.playerTicks(level)-counter.lastTick()>8L*CalendarDate.DAY)level.destroyBlock(pos,true);}
    }
    static boolean generate(WorldGenLevel level,BlockPos origin,RandomSource random)
    {
        if(!level.getBlockState(origin.below()).is(GROUND))return false;
        BlockPos.MutableBlockPos pos=origin.mutable();BlockState state=living().defaultBlockState().setValue(BerryPlants.LIFE,BerryPlants.Life.HEALTHY);
        for(int stage=0;stage<=2;stage++)
        {
            int height=random.nextIntBetweenInclusive(2,3);
            for(int k=1;k<height;k++)
            {
                level.setBlock(pos,state.setValue(BerryPlants.STAGE,stage),2);
                if(level.getBlockEntity(pos) instanceof BerryData data){data.stem=origin;data.setChanged();}
                pos.move(Direction.UP);if(stage==2)return true;
            }
        }
        return false;
    }
}

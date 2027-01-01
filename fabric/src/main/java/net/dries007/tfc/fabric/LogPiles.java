/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS;

final class LogPiles
{
    static final IntegerProperty COUNT=IntegerProperty.create("count",1,16);
    static final TagKey<Item> LOGS=TagKey.create(Registries.ITEM,LFC.id("log_pile_logs"));
    private static final TagKey<Block> INSULATION=TagKey.create(Registries.BLOCK,LFC.id("charcoal_pit_insulation"));
    static Block pile,burning; static Item recovery;
    static BlockEntityType<LogPileData> pileType;
    static BlockEntityType<BurningLogPileData> burningType;
    static void register()
    {
        pile=LFC.blockOnly("log_pile",Pile::new); burning=LFC.blockOnly("burning_log_pile",Burning::new);
        pileType=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("log_pile"),FabricBlockEntityTypeBuilder.create(LogPileData::new,pile).build());
        burningType=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("burning_log_pile"),FabricBlockEntityTypeBuilder.create(BurningLogPileData::new,burning).build());
        recovery=LFC.item("log_pile_recovery",p->new BlockItem(pile,p.stacksTo(1).overrideDescription("block.tfc.log_pile")));
        FlammableBlockRegistry.getDefaultInstance().add(pile,30,60);
        FlammableBlockRegistry.getDefaultInstance().add(burning,5,5);
        CharcoalConfig.register();
        UseBlockCallback.EVENT.register((player,level,hand,hit)->place(player,level,hand,hit));
    }
    private static InteractionResult place(Player player,Level level,InteractionHand hand,BlockHitResult hit)
    {
        ItemStack held=player.getItemInHand(hand);
        if(!player.isShiftKeyDown() || !player.mayBuild() || !held.is(LOGS)) return InteractionResult.PASS;
        BlockPos clicked=hit.getBlockPos(); BlockState state=level.getBlockState(clicked);
        if(state.getBlock() instanceof Pile)
        {
            if(level instanceof ServerLevel server && level.mayInteract(player,clicked) && level.getBlockEntity(clicked) instanceof LogPileData data && data.ready())
            {
                long now=CalendarSystem.playerTicks(server); boolean all=data.placement && now-data.lastClick<6;
                insertUp(server,clicked,held,all,player); data.lastClick=now; data.placement=true; data.setChanged();
            }
            return InteractionResult.SUCCESS;
        }
        BlockPos target=state.canBeReplaced() ? clicked : clicked.relative(hit.getDirection());
        BlockState next=pile.defaultBlockState().setValue(HORIZONTAL_AXIS,player.getDirection().getAxis());
        if(!level.getBlockState(target).canBeReplaced() || !level.mayInteract(player,target)
            || !player.mayUseItemAt(target,hit.getDirection(),held) || !next.canSurvive(level,target)
            || !level.isUnobstructed(next,target,CollisionContext.of(player))) return InteractionResult.PASS;
        if(level instanceof ServerLevel server && level.setBlock(target,next,Block.UPDATE_ALL) && level.getBlockEntity(target) instanceof LogPileData data)
        {
            ItemStack one=held.copyWithCount(1); data.insert(one,false); if(!player.isCreative()) held.shrink(1);
            data.lastClick=CalendarSystem.playerTicks(server); data.placement=true; data.setChanged();
            placeSound((ServerLevel)level,target);
        }
        return InteractionResult.SUCCESS;
    }
    private static void placeSound(ServerLevel level,BlockPos pos)
    {
        final var sounds=pile.defaultBlockState().getSounds(level);
        sounds.placeSound().ifPresent(sound->level.playSound(null,pos,sound.value(),SoundSource.BLOCKS,(sounds.volume()+1)/2,sounds.pitch()*.8f));
    }
    private static void insertUp(ServerLevel level,BlockPos pos,ItemStack held,boolean all,Player player)
    {
        BlockPos cursor=pos;
        ItemStack source=player.isCreative() ? held.copy() : held;
        for(int height=0;height<level.getMaxY()-pos.getY() && !source.isEmpty();height++,cursor=cursor.above())
        {
            BlockState state=level.getBlockState(cursor);
            if(!(state.getBlock() instanceof Pile))
            {
                if(!state.isAir() || !level.mayInteract(player,cursor) || !pile.defaultBlockState().canSurvive(level,cursor)) return;
                BlockState below=level.getBlockState(cursor.below());
                if(!level.setBlockAndUpdate(cursor,pile.defaultBlockState().setValue(HORIZONTAL_AXIS,below.getValue(HORIZONTAL_AXIS)))) return;
            }
            if(!(level.getBlockEntity(cursor) instanceof LogPileData data) || !data.ready()) return;
            boolean moved=data.insert(source,all); if(moved) placeSound((ServerLevel)level,cursor);
            if(moved && !all || !all && !source.isEmpty() && data.count()<16) return;
        }
    }
    static boolean light(ServerLevel level,BlockPos pos)
    {
        if(!(level.getBlockEntity(pos) instanceof LogPileData data) || !data.canBurn() || data.count()==0) return false;
        int logs=data.count(); BlockState old=level.getBlockState(pos); data.converting=true;
        if(!level.setBlockAndUpdate(pos,burning.defaultBlockState().setValue(HORIZONTAL_AXIS,old.getValue(HORIZONTAL_AXIS)).setValue(COUNT,old.getValue(COUNT)))) { data.converting=false; return false; }
        if(!(level.getBlockEntity(pos) instanceof BurningLogPileData lit)) return false;
        lit.light(level,logs); level.playSound(null,pos,SoundEvents.BLAZE_SHOOT,SoundSource.BLOCKS,1f,1f); spread(level,pos);
        return true;
    }
    private static void spread(ServerLevel level,BlockPos pos)
    {
        for(Direction side:Direction.values())
        {
            BlockPos at=pos.relative(side); BlockState state=level.getBlockState(at);
            var flammable=FlammableBlockRegistry.getDefaultInstance().get(state.getBlock());
            boolean cover=state.is(INSULATION) || (flammable==null || flammable.getBurnOdds()<=0) && state.isFaceSturdy(level,at,side.getOpposite());
            if(cover)
            { if(state.getBlock() instanceof Pile) level.scheduleTick(at,state.getBlock(),30); }
            else if(state.isAir()) level.setBlockAndUpdate(at,Blocks.FIRE.defaultBlockState());
            else if(level.getRandom().nextInt(7)==0) { level.setBlockAndUpdate(pos,Blocks.FIRE.defaultBlockState()); return; }
        }
    }
    static VoxelShape shape(Direction.Axis axis,int count,boolean based)
    {
        int layer=(count-1)/4,row=(count-1)%4+1; VoxelShape lower=Block.box(0,0,0,16,4*layer,16);
        VoxelShape upper=axis==Direction.Axis.X ? Block.box(0,4*layer,0,16,4*layer+4,4*row) : Block.box(16-4*row,4*layer,0,16,4*layer+4,16);
        VoxelShape result=Shapes.or(lower,upper); return based && count<4 ? Shapes.or(result,Block.box(.25,0,.25,15.75,1,15.75)) : result;
    }
    static final class Pile extends BaseEntityBlock
    {
        Pile(Properties p) { super(p.strength(.6f).sound(BlockSoundSets.WOOD).noOcclusion()); registerDefaultState(defaultBlockState().setValue(HORIZONTAL_AXIS,Direction.Axis.X).setValue(COUNT,1)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(HORIZONTAL_AXIS,COUNT); }
        @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s) { return new LogPileData(p,s); }
        @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c) { return shape(s.getValue(HORIZONTAL_AXIS),s.getValue(COUNT),true); }
        @Override protected VoxelShape getCollisionShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c) { return shape(s.getValue(HORIZONTAL_AXIS),s.getValue(COUNT),false); }
        @Override protected boolean canSurvive(BlockState s,LevelReader l,BlockPos p) { BlockState below=l.getBlockState(p.below()); return below.getBlock() instanceof Pile || below.isFaceSturdy(l,p.below(),Direction.UP); }
        @Override protected BlockState updateShape(BlockState s,LevelReader l,ScheduledTickAccess ticks,BlockPos p,Direction d,BlockPos n,BlockState neighbor,RandomSource r)
        { if(d==Direction.DOWN && !s.canSurvive(l,p)) return Blocks.AIR.defaultBlockState(); if(neighbor.is(BlockTags.FIRE)) ticks.scheduleTick(p,this,1); return s; }
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r) { light(l,p); }
        @Override public ItemStack getCloneItemStack(LevelReader level,BlockPos pos,BlockState state,boolean includeData)
        {
            if(level.getBlockEntity(pos) instanceof LogPileData data)
                for(ItemStack stack:data.items) if(!stack.isEmpty()) return stack.copy();
            return ItemStack.EMPTY;
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player player,BlockHitResult hit)
        {
            if(player.isShiftKeyDown()) return InteractionResult.PASS;
            if(l instanceof ServerLevel server)
            {
                BlockPos top=p; while(server.getBlockState(top.above()).getBlock() instanceof Pile) top=top.above();
                if(server.getBlockEntity(top) instanceof LogPileData data && data.ready())
                {
                    long now=CalendarSystem.playerTicks(server); boolean all=!data.placement && now-data.lastClick<=10;
                    for(int i=0;i<16;i++) if(!data.items.get(i).isEmpty())
                    { ItemStack item=data.items.get(i).split(1); if(!player.getInventory().add(item)) player.drop(item,false,net.minecraft.util.Prediction.SERVER_ONLY); if(!all) break; }
                    data.lastClick=now; data.placement=false; data.refresh();
                }
            }
            return InteractionResult.SUCCESS;
        }
    }
    static final class Burning extends BaseEntityBlock
    {
        Burning(Properties p) { super(p.strength(.6f).sound(BlockSoundSets.WOOD).noOcclusion().randomTicks()); registerDefaultState(defaultBlockState().setValue(HORIZONTAL_AXIS,Direction.Axis.X).setValue(COUNT,1)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(HORIZONTAL_AXIS,COUNT); }
        @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s) { return new BurningLogPileData(p,s); }
        @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> actual) { return l.isClientSide()?null:createTickerHelper(actual,burningType,BurningLogPileData::tick); }
        @Override protected void randomTick(BlockState s,ServerLevel l,BlockPos p,RandomSource r) { spread(l,p); }
        @Override public void animateTick(BlockState state,Level level,BlockPos pos,RandomSource random)
        {
            if(!level.getBlockState(pos.above(2)).canBeReplaced()) return;
            double x=pos.getX()+random.nextFloat(), y=pos.getY()+1.125, z=pos.getZ()+random.nextFloat();
            level.addParticle(net.minecraft.core.particles.ParticleTypes.SMOKE,x,y,z,0,.1+.1*random.nextFloat(),0);
            if(random.nextInt(12)==0) level.playLocalSound(x,y,z,SoundEvents.CAMPFIRE_CRACKLE,SoundSource.BLOCKS,.5f+random.nextFloat(),.6f+random.nextFloat()*.7f,false);
            level.addParticle(net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE,x,y,z,(.5-random.nextFloat())/10,.1+random.nextFloat()/8,(.5-random.nextFloat())/10);
        }
        @Override protected VoxelShape getVisualShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c) { return shape(s.getValue(HORIZONTAL_AXIS),s.getValue(COUNT),false); }
        @Override public ItemStack getCloneItemStack(LevelReader l,BlockPos p,BlockState s,boolean includeData) { return new ItemStack(Items.CHARCOAL); }
    }
    private LogPiles() {}
}

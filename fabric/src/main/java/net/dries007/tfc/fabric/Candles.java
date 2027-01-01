/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.nio.file.Files;
import java.util.Properties;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.dries007.tfc.fabric.common.component.food.FoodData;

final class Candles
{
    private static volatile int burnTicks=288000;
    static int burnTicks() { return burnTicks; }
    private Candles() {}
    static void reset() { burnTicks=288000; }
    static void register()
    {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> loadConfig());
        LFC.block("cake",p->new Cake(p.pushReaction(PushReaction.POPPED).mapColor(MapColor.SNOW).strength(0.5f).sound(BlockSoundSets.WOOL)));
        registerPair("");
        for(DyeColor dye:DyeColor.values()) registerPair("/"+dye.getName());
    }
    private static void registerPair(String suffix)
    {
        Candle candle=(Candle)LFC.blockOnly("candle"+suffix,Candle::new);
        CandleCake cake=(CandleCake)LFC.blockOnly("candle_cake"+suffix,p->new CandleCake(candle, suffix.isEmpty() ? p.pushReaction(PushReaction.POPPED) : p.noOcclusion()));
        BerryTickCounter.support(candle); BerryTickCounter.support(cake);
        Item item=LFC.item("candle"+suffix,p->new CandleItem(candle,cake,p.useBlockDescriptionPrefix()));
        ((BlockItem)item).registerBlocks(Item.BY_BLOCK,item);
    }
    private static void loadConfig()
    {
        var file=FabricLoader.getInstance().getConfigDir().resolve("tfc-candles.properties");
        var properties=new Properties();
        try
        {
            Files.createDirectories(file.getParent());
            if(!Files.exists(file)) Files.writeString(file,"# Candle burnout in calendar player ticks; -1 disables burnout.\ncandleTicks=288000\n");
            try(var reader=Files.newBufferedReader(file)) { properties.load(reader); }
            burnTicks=net.dries007.tfc.fabric.config.TFCConfig.SERVER.candleTicks.get();
        }
        catch(Exception e) { burnTicks=net.dries007.tfc.fabric.config.TFCConfig.SERVER.candleTicks.get(); LFC.LOGGER.warn("Could not read candle settings from {}",file,e); }
    }
    private static void reset(ServerLevel level,BlockPos pos)
    {
        if(level.getBlockEntity(pos) instanceof BerryTickCounter timer) timer.reset(level);
        else level.scheduleTick(pos,level.getBlockState(pos).getBlock(),1);
    }
    private static void changed(BlockState state,Level level,BlockPos pos,BlockState old)
    {
        if(level instanceof ServerLevel server && state.getValue(AbstractCandleBlock.LIT)
            && (!old.hasProperty(AbstractCandleBlock.LIT) || !old.getValue(AbstractCandleBlock.LIT))) reset(server,pos);
    }
    private static void expire(BlockState state,ServerLevel level,BlockPos pos)
    {
        if(!state.getValue(AbstractCandleBlock.LIT) || !(level.getBlockEntity(pos) instanceof BerryTickCounter timer)) return;
        long last=timer.lastTick();
        if(last==Integer.MIN_VALUE) { timer.reset(level); return; }
        if(burnTicks>0 && CalendarSystem.playerTicks(level)-last>burnTicks)
            level.setBlockAndUpdate(pos,state.setValue(AbstractCandleBlock.LIT,false));
    }
    /** Handles dry TFC candles, including re-lighting an already burning candle to refresh its timer. */
    static boolean light(ServerLevel level,BlockPos pos,Player player)
    {
        BlockState old=level.getBlockState(pos);
        if(!(old.getBlock() instanceof Candle || old.getBlock() instanceof CandleCake) || !old.getFluidState().isEmpty()) return false;
        if(!old.getValue(AbstractCandleBlock.LIT) && !level.setBlockAndUpdate(pos,old.setValue(AbstractCandleBlock.LIT,true))) return false;
        reset(level,pos);
        if(!old.getValue(AbstractCandleBlock.LIT) && player instanceof ServerPlayer serverPlayer) StoneAdvancements.lit(serverPlayer,old);
        return true;
    }
    private static boolean ignition(ItemStack stack)
    { return stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE) || stack.is(LFC.item("firestarter")) || stack.is(LFC.item("flint_and_pyrite")); }
    static final class Candle extends CandleBlock implements EntityBlock
    {
        Candle(Properties p) { super(p.pushReaction(PushReaction.POPPED).mapColor(MapColor.SAND).randomTicks().noOcclusion().strength(0.1f).sound(BlockSoundSets.CANDLE)
            .lightLevel(s->s.getValue(LIT) ? 3*s.getValue(CANDLES)+2 : 0)); }
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new BerryTickCounter(pos,state); }
        @Override protected void onPlace(BlockState s,Level l,BlockPos p,BlockState old,boolean moved) { super.onPlace(s,l,p,old,moved); changed(s,l,p,old); }
        @Override protected void randomTick(BlockState s,ServerLevel l,BlockPos p,RandomSource r) { expire(s,l,p); }
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r) { if(s.getValue(LIT) && l.getBlockEntity(p) instanceof BerryTickCounter timer && timer.lastTick()==Integer.MIN_VALUE) timer.reset(l); }
        @Override protected InteractionResult useItemOn(ItemStack stack,BlockState s,Level l,BlockPos p,Player player,InteractionHand h,BlockHitResult hit)
        { return ignition(player.getMainHandItem()) ? InteractionResult.PASS : super.useItemOn(stack,s,l,p,player,h,hit); }
    }
    static final class CandleCake extends CandleCakeBlock implements EntityBlock
    {
        private final Candle candle;
        CandleCake(Candle candle,Properties p)
        { super(candle,p.mapColor(MapColor.SAND).randomTicks().strength(0.5f).sound(BlockSoundSets.WOOL).lightLevel(s->s.getValue(LIT) ? 3 : 0)); this.candle=candle; }
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new BerryTickCounter(pos,state); }
        @Override protected void onPlace(BlockState s,Level l,BlockPos p,BlockState old,boolean moved) { super.onPlace(s,l,p,old,moved); changed(s,l,p,old); }
        @Override protected void randomTick(BlockState s,ServerLevel l,BlockPos p,RandomSource r) { expire(s,l,p); }
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r) { if(s.getValue(LIT) && l.getBlockEntity(p) instanceof BerryTickCounter timer && timer.lastTick()==Integer.MIN_VALUE) timer.reset(l); }
        @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
        {
            if(ignition(player.getMainHandItem())) return InteractionResult.PASS;
            if(stack.isEmpty() && hit.getLocation().y-pos.getY()>0.5 && state.getValue(LIT))
            { extinguish(player,state,level,pos); return InteractionResult.SUCCESS; }
            return eatCake(level,pos,player,true,candle);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
        {
            if(ignition(player.getMainHandItem())) return InteractionResult.PASS;
            if(hit.getLocation().y-pos.getY()>0.5 && state.getValue(LIT))
            { extinguish(player,state,level,pos); return InteractionResult.SUCCESS; }
            return eatCake(level,pos,player,true,candle);
        }
        @Override protected ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader l,BlockPos p,BlockState s,boolean data)
        { return new ItemStack(LFC.item("cake")); }
    }
    private static InteractionResult eatCake(Level level,BlockPos pos,Player player,boolean hasCandle,Block candle)
    {
        if(!player.canEat(false)) return InteractionResult.PASS;
        BlockState old=level.getBlockState(pos);
        int bites=hasCandle ? 0 : old.getValue(CakeBlock.BITES);
        if(level instanceof ServerLevel server)
        {
            if(player instanceof ServerPlayer serverPlayer) Survival.eat(serverPlayer,FoodData.CAKE);
            player.awardStat(Stats.EAT_CAKE_SLICE);
            level.gameEvent(player,GameEvent.EAT,pos);
            if(bites<6) level.setBlockAndUpdate(pos,LFC.block("cake").defaultBlockState().setValue(CakeBlock.BITES,bites+1));
            else { level.removeBlock(pos,false); level.gameEvent(player,GameEvent.BLOCK_DESTROY,pos); }
            if(hasCandle) Block.popResource(server,pos,new ItemStack(candle));
        }
        return InteractionResult.SUCCESS;
    }
    private static final class Cake extends CakeBlock
    {
        Cake(Properties p) { super(p); }
        @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
        { return stack.getItem() instanceof CandleItem ? InteractionResult.PASS : eatCake(level,pos,player,false,null); }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
        { return eatCake(level,pos,player,false,null); }
    }
    private static final class CandleItem extends BlockItem
    {
        private final Block cake;
        CandleItem(Block candle,Block cake,Properties p) { super(candle,p); this.cake=cake; }
        @Override public InteractionResult useOn(UseOnContext context)
        {
            Level level=context.getLevel(); BlockPos pos=context.getClickedPos(); BlockState state=level.getBlockState(pos);
            Player player=context.getPlayer(); ItemStack stack=context.getItemInHand();
            if(state.is(LFC.block("cake")) && state.getValue(CakeBlock.BITES)==0 && player!=null)
            {
                if(!level.mayInteract(player,pos) || !player.mayUseItemAt(pos,context.getClickedFace(),stack)) return InteractionResult.FAIL;
                if(level instanceof ServerLevel server && level.setBlockAndUpdate(pos,cake.defaultBlockState()))
                { stack.consume(1,player); player.awardStat(Stats.ITEM_USED.get(this)); level.playSound(null,pos,SoundEvents.CAKE_ADD_CANDLE,SoundSource.BLOCKS,1,1); level.gameEvent(player,GameEvent.BLOCK_CHANGE,pos); }
                return InteractionResult.SUCCESS;
            }
            return super.useOn(context);
        }
    }
}

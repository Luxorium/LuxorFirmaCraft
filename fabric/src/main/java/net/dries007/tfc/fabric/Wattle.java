/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Original frame, woven, daubed and dyeable wattle states. */
class Wattle extends Block
{
    static final BooleanProperty TOP=BooleanProperty.create("top"), BOTTOM=BooleanProperty.create("bottom"),
        LEFT=BooleanProperty.create("left"), RIGHT=BooleanProperty.create("right"), WOVEN=BooleanProperty.create("woven");
    static final TagKey<Item> STICKS=TagKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("c","rods/wooden"));
    private static SoundEvent wovenSound,daubSound,dyeSound;
    final boolean plain;

    static void register()
    {
        wovenSound=sound("woven"); daubSound=sound("daubed"); dyeSound=sound("dyed");
        LFC.block("wattle",p->new Plain(p));
        LFC.block("wattle/unstained",p->new Wattle(p,false));
        for(DyeColor dye:DyeColor.values()) LFC.block("wattle/"+dye.getName(),p->new Wattle(p,false));
    }
    private static SoundEvent sound(String name)
    { var id=LFC.id("block.wattle."+name); return Registry.register(BuiltInRegistries.SOUND_EVENT,id,SoundEvent.createVariableRangeEvent(id)); }
    Wattle(Properties properties,boolean plain)
    {
        super((plain ? properties.noOcclusion() : properties).mapColor(MapColor.WOOD).strength(0.3f).sound(BlockSoundSets.SCAFFOLDING));
        this.plain=plain;
        registerDefaultState(defaultBlockState().setValue(TOP,false).setValue(BOTTOM,false).setValue(LEFT,false).setValue(RIGHT,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(TOP,BOTTOM,LEFT,RIGHT); }
    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos) { return !level.getBlockState(pos.below()).canBeReplaced(); }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction side,BlockPos other,BlockState neighbor,RandomSource random)
    { return canSurvive(state,level,pos) ? state : Blocks.AIR.defaultBlockState(); }
    private static BooleanProperty section(BlockState state,BlockPos pos,BlockHitResult hit,boolean adding)
    {
        Direction d=hit.getDirection(); if(d.getAxis()==Direction.Axis.Y) return null;
        double y=hit.getLocation().y-pos.getY();
        double horizontal=d.getAxis()==Direction.Axis.Z ? hit.getLocation().x-pos.getX() : hit.getLocation().z-pos.getZ();
        if(y>0.75 && state.getValue(TOP)!=adding) return TOP;
        if(y<0.25 && state.getValue(BOTTOM)!=adding) return BOTTOM;
        if(horizontal<0.5 && state.getValue(LEFT)!=adding) return LEFT;
        if(horizontal>0.5 && state.getValue(RIGHT)!=adding) return RIGHT;
        return null;
    }
    private static BlockState copyBars(BlockState from,BlockState into)
    { return into.setValue(TOP,from.getValue(TOP)).setValue(BOTTOM,from.getValue(BOTTOM)).setValue(LEFT,from.getValue(LEFT)).setValue(RIGHT,from.getValue(RIGHT)); }
    /** Shared read-only preview for the exact transformation performed by a right click. */
    static BlockState preview(BlockState state,BlockPos pos,Player player,ItemStack item,BlockHitResult hit)
    {
        if(!(state.getBlock() instanceof Wattle block)) return null;
        if(block.plain && state.getValue(Plain.FLUID)!=Plain.Fluid.EMPTY) return null;
        if(block.plain && !state.getValue(WOVEN) && item.is(STICKS) && item.getCount()>=4) return state.setValue(WOVEN,true);
        if(block.plain && state.getValue(WOVEN) && item.is(LFC.item("daub"))) return copyBars(state,LFC.block("wattle/unstained").defaultBlockState());
        if(item.isEmpty() && player.isShiftKeyDown())
        {
            BooleanProperty bar=section(state,pos,hit,false); return bar==null ? null : state.setValue(bar,false);
        }
        if(item.is(STICKS))
        {
            BooleanProperty bar=section(state,pos,hit,true); return bar==null ? null : state.setValue(bar,true);
        }
        if(!block.plain && item.getItem() instanceof net.minecraft.world.item.DyeItem)
        {
            DyeColor dye=item.get(net.minecraft.core.component.DataComponents.DYE);
            if(dye!=null)
            {
                BlockState result=copyBars(state,LFC.block("wattle/"+dye.getName()).defaultBlockState());
                return result.getBlock()==state.getBlock() ? null : result;
            }
        }
        return null;
    }
    static InteractionResult change(Level level,BlockPos pos,BlockState state,Player player,ItemStack stack,int count,SoundEvent sound)
    {
        if(level instanceof ServerLevel server)
        {
            if(!level.setBlockAndUpdate(pos,state)) return InteractionResult.FAIL;
            stack.consume(count,player); server.playSound(null,pos,sound,SoundSource.BLOCKS,1,1);
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
    {
        if(hand!=InteractionHand.MAIN_HAND) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if(stack.is(STICKS))
        {
            BooleanProperty bar=section(state,pos,hit,true);
            return bar==null ? InteractionResult.FAIL : change(level,pos,state.setValue(bar,true),player,stack,1,wovenSound);
        }
        if(!plain && stack.getItem() instanceof net.minecraft.world.item.DyeItem)
        {
            DyeColor dye=stack.get(net.minecraft.core.component.DataComponents.DYE);
            if(dye!=null)
            {
                BlockState changed=copyBars(state,LFC.block("wattle/"+dye.getName()).defaultBlockState());
                return changed.getBlock()==state.getBlock() ? InteractionResult.TRY_WITH_EMPTY_HAND : change(level,pos,changed,player,stack,1,dyeSound);
            }
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
    {
        if(!player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        BooleanProperty bar=section(state,pos,hit,false); if(bar==null) return InteractionResult.PASS;
        if(level instanceof ServerLevel server)
        {
            if(!level.setBlockAndUpdate(pos,state.setValue(bar,false))) return InteractionResult.FAIL;
            player.getInventory().placeItemBackInInventory(new ItemStack(Items.STICK),Prediction.SERVER_ONLY);
            server.playSound(null,pos,wovenSound,SoundSource.BLOCKS,1,1);
        }
        return InteractionResult.SUCCESS;
    }
    static final class Plain extends Wattle implements LiquidBlockContainer,BucketPickup
    {
        enum Fluid implements StringRepresentable { EMPTY,WATER,SALT_WATER; public String getSerializedName(){return name().toLowerCase(Locale.ROOT);} }
        static final EnumProperty<Fluid> FLUID=EnumProperty.create("fluid",Fluid.class);
        Plain(Properties p) { super(p,true); registerDefaultState(defaultBlockState().setValue(WOVEN,false).setValue(FLUID,Fluid.EMPTY)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { super.createBlockStateDefinition(b); b.add(WOVEN,FLUID); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        { return defaultBlockState().setValue(FLUID,fluid(context.getLevel().getFluidState(context.getClickedPos()))); }
        private static Fluid fluid(FluidState state)
        {
            if(state.getType()==Fluids.WATER || state.getType()==RiverWater.RIVER) return Fluid.WATER;
            if(state.getType()==RiverWater.SALT) return Fluid.SALT_WATER;
            return Fluid.EMPTY;
        }
        @Override protected FluidState getFluidState(BlockState state)
        { return switch(state.getValue(FLUID)) { case EMPTY -> Fluids.EMPTY.defaultFluidState(); case WATER -> Fluids.WATER.getSource(); case SALT_WATER -> ((FlowingFluid)RiverWater.SALT).getSource(); }; }
        @Override protected VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext ctx)
        { return state.getValue(WOVEN) ? super.getCollisionShape(state,level,pos,ctx) : Shapes.empty(); }
        @Override protected VoxelShape getOcclusionShape(BlockState state) { return state.getValue(WOVEN) ? super.getOcclusionShape(state) : Shapes.empty(); }
        @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction side,BlockPos other,BlockState neighbor,RandomSource random)
        {
            if(!state.getFluidState().isEmpty()) ticks.scheduleTick(pos,state.getFluidState().getType(),state.getFluidState().getType().getTickDelay(level));
            BlockState result=super.updateShape(state,level,ticks,pos,side,other,neighbor,random);
            return result.isAir() ? state.getFluidState().createLegacyBlock() : result;
        }
        @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
        {
            if(hand!=InteractionHand.MAIN_HAND || state.getValue(FLUID)!=Fluid.EMPTY) return InteractionResult.TRY_WITH_EMPTY_HAND;
            if(!state.getValue(WOVEN) && stack.is(STICKS) && stack.getCount()>=4) return change(level,pos,state.setValue(WOVEN,true),player,stack,4,wovenSound);
            if(state.getValue(WOVEN) && stack.is(LFC.item("daub"))) return change(level,pos,copyBars(state,LFC.block("wattle/unstained").defaultBlockState()),player,stack,1,daubSound);
            return super.useItemOn(stack,state,level,pos,player,hand,hit);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
        { return state.getValue(FLUID)==Fluid.EMPTY ? super.useWithoutItem(state,level,pos,player,hit) : InteractionResult.PASS; }
        @Override public boolean canPlaceLiquid(LivingEntity entity,BlockGetter level,BlockPos pos,BlockState state,FluidState fluid)
        { return state.getValue(FLUID)==Fluid.EMPTY && fluid.isSource() && fluid(fluid)!=Fluid.EMPTY; }
        @Override public boolean placeLiquid(LevelAccessor level,BlockPos pos,BlockState state,FluidState fluid)
        {
            if(!canPlaceLiquid(null,level,pos,state,fluid)) return false;
            if(!level.isClientSide()) { level.setBlock(pos,state.setValue(FLUID,fluid(fluid)),UPDATE_ALL); level.scheduleTick(pos,fluid.getType(),fluid.getType().getTickDelay(level)); }
            return true;
        }
        @Override public ItemStack pickupBlock(LivingEntity e,LevelAccessor level,BlockPos pos,BlockState state)
        {
            Fluid fluid=state.getValue(FLUID); if(fluid==Fluid.EMPTY || !level.setBlock(pos,state.setValue(FLUID,Fluid.EMPTY),UPDATE_ALL)) return ItemStack.EMPTY;
            return new ItemStack(fluid==Fluid.WATER ? Items.WATER_BUCKET : LFC.item("bucket/salt_water"));
        }
        @Override public Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
        @Override public void fallOn(Level level,BlockState state,BlockPos pos,Entity entity,double distance)
        { super.fallOn(level,state,pos,entity,distance); if(distance>3) level.destroyBlock(pos,true); }
    }
}

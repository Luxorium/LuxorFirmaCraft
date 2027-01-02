/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Locale;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class Composter extends BaseEntityBlock
{
    enum CompostType implements StringRepresentable { NORMAL,READY,ROTTEN; public String getSerializedName() { return name().toLowerCase(Locale.ROOT); } }
    static final IntegerProperty STAGE=IntegerProperty.create("stage",0,8);
    static final EnumProperty<CompostType> TYPE=EnumProperty.create("type",CompostType.class);
    private static BlockEntityType<Data> entityType;
    private static final VoxelShape[] SHAPES=new VoxelShape[9];
    static { for(int i=0;i<9;i++) SHAPES[i]=Shapes.join(Shapes.block(),box(1,Math.max(2,i*2),1,15,16,15),BooleanOp.ONLY_FIRST); }
    static void register()
    {
        LFC.item("compost",Item::new); LFC.item("rotten_compost",RottenCompost::new);
        Block block=LFC.block("composter",Composter::new);
        entityType=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("composter"),FabricBlockEntityTypeBuilder.create(Data::new,block).build());
        ItemStorage.SIDED.registerForBlockEntity(Data::storage,entityType);
        FlammableBlockRegistry.getDefaultInstance().add(block,90,60);
        ComposterConfig.register();
    }
    Composter(Properties p) { super(p.strength(.6f).noOcclusion().sound(BlockSoundSets.WOOD).randomTicks()); registerDefaultState(defaultBlockState().setValue(STAGE,0).setValue(TYPE,CompostType.NORMAL)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(STAGE,TYPE); }
    @Override protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) { return net.minecraft.world.level.block.RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) { return SHAPES[state.getValue(STAGE)]; }
    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos)
    { BlockPos below=pos.below(); BlockState support=level.getBlockState(below); return support.isFaceSturdy(level,below,Direction.UP) || support.is(TagKey.create(Registries.BLOCK,LFC.id("solid_top_face"))); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) { BlockState state=defaultBlockState(); return state.canSurvive(context.getLevel(),context.getClickedPos())?state:null; }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction dir,BlockPos neighbor,BlockState next,RandomSource random)
    { return dir==Direction.DOWN && !state.canSurvive(level,pos)?Blocks.AIR.defaultBlockState():super.updateShape(state,level,ticks,pos,dir,neighbor,next,random); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Data(pos,state); }
    @Override public void animateTick(BlockState state,Level level,BlockPos pos,RandomSource random)
    {
        if (state.getValue(TYPE)==CompostType.NORMAL) return;
        final double x=pos.getX()+random.nextDouble(), y=pos.getY()+1+random.nextDouble()/5, z=pos.getZ()+random.nextDouble();
        for (int i=0,count=random.nextInt(5);i<count;i++)
            level.addParticle(state.getValue(TYPE)==CompostType.READY?Particles.COMPOST_READY:Particles.COMPOST_ROTTEN,x,y,z,0,0,0);
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack)
    { super.setPlacedBy(level,pos,state,placer,stack); if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof Data data) data.resetCounter(server); }
    @Override protected boolean isRandomlyTicking(BlockState state) { return state.getValue(TYPE)!=CompostType.ROTTEN; }
    @Override protected void randomTick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
    { if (level.getBlockEntity(pos) instanceof Data data) data.process(level); }
    @Override protected InteractionResult useItemOn(ItemStack held,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
    { return level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof Data data?data.use(server,player,held):InteractionResult.SUCCESS; }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
    { return level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof Data data?data.use(server,player,player.getMainHandItem()):InteractionResult.SUCCESS; }
    @Override protected java.util.List<ItemStack> getDrops(BlockState state,LootParams.Builder loot)
    { return loot.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Data data && !data.editable()?java.util.List.of():super.getDrops(state,loot); }

    private static final class RottenCompost extends Item
    {
        RottenCompost(Properties p) { super(p); }
        @Override public InteractionResult useOn(net.minecraft.world.item.context.UseOnContext context)
        {
            Level world=context.getLevel(); BlockPos pos=context.getClickedPos(); BlockState state=world.getBlockState(pos);
            if (state.getBlock() instanceof CropPlant crop && crop.def.tall() && state.getValue(CropState.PART)==WildCropSeason.Part.TOP)
            { pos=pos.below(); state=world.getBlockState(pos); }
            if (!(state.getBlock() instanceof CropPlant crop)) return super.useOn(context);
            if (world instanceof ServerLevel server && server.getBlockEntity(pos) instanceof CropData data)
            {
                crop.die(server,pos,state,data.growth()>=1f);
                if (context.getPlayer() instanceof net.minecraft.server.level.ServerPlayer player) StoneAdvancements.generic(player,"rotten_compost_kill");
                context.getItemInHand().shrink(1);
            }
            return InteractionResult.SUCCESS;
        }
    }

    static final class Data extends BlockEntity
    {
        private static final TagKey<Item> POISON=tag("compost_poisons"), BROWN_LOW=tag("compost_browns/low"), BROWN_MED=tag("compost_browns/medium"), BROWN_HIGH=tag("compost_browns/high"), GREEN_LOW=tag("compost_greens/low"), GREEN_MED=tag("compost_greens/medium"), GREEN_HIGH=tag("compost_greens/high");
        private static TagKey<Item> tag(String name) { return TagKey.create(Registries.ITEM,LFC.id(name)); }
        private int green,brown;
        private long lastUpdateTick=Integer.MIN_VALUE;
        private boolean playerClock = true;
        private CompoundTag unresolved;
        private final NonNullList<ItemStack> inventory=NonNullList.withSize(1,ItemStack.EMPTY);
        Data(BlockPos pos,BlockState state) { super(entityType,pos,state); }
        boolean editable() { return unresolved==null && green>=0 && green<=16 && brown>=0 && brown<=16; }
        int green() { return green; } int brown() { return brown; }
        private void sync(ServerLevel level) { setChanged(); level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS); }
        void resetCounter(ServerLevel level) { lastUpdateTick=CalendarSystem.playerTicks(level); playerClock=true; setChanged(); }
        private void reset(ServerLevel level)
        { green=0; brown=0; inventory.set(0,ItemStack.EMPTY); resetCounter(level); level.setBlockAndUpdate(worldPosition,getBlockState().setValue(TYPE,CompostType.NORMAL).setValue(STAGE,0)); sync(level); }
        long remaining(ServerLevel level)
        {
            final long duration = readyTicks(level);
            final long start = playerClock ? lastUpdateTick : CalendarSystem.importCalendarTimer(level, lastUpdateTick, 0, duration + 1);
            return duration - (CalendarSystem.playerTicks(level) - start);
        }
        long readyTicks(ServerLevel level)
        {
            float rainfall=ClimateModels.get(level).averageRainfall(level,worldPosition);
            long ticks=ComposterConfig.ticks();
            if (rainfall<150) ticks*=(long)((150-rainfall)/50+1); else if (rainfall>350) ticks*=(long)((rainfall-350)/50+1);
            for(Direction d:Direction.Plane.HORIZONTAL) { BlockPos neighbor=worldPosition.relative(d); if (level.hasChunkAt(neighbor) && level.getBlockState(neighbor).getBlock() instanceof Composter) ticks=(long)(ticks*1.05f); }
            return ticks;
        }
        void process(ServerLevel level)
        {
            if (!editable()) return;
            if (!playerClock)
            {
                lastUpdateTick = CalendarSystem.importCalendarTimer(level, lastUpdateTick, 0, readyTicks(level) + 1);
                playerClock = true;
                setChanged();
            }
            if (getBlockState().getValue(TYPE)==CompostType.ROTTEN) PestAnimal.tickInfestation(level,worldPosition,5,null);
            if (getBlockState().getValue(TYPE)==CompostType.READY && inventory.get(0).isEmpty()) { reset(level); return; }
            if (green>=16 && brown>=16 && getBlockState().getValue(TYPE)!=CompostType.ROTTEN && remaining(level)<0)
            { inventory.set(0,new ItemStack(LFC.item("compost"))); level.setBlockAndUpdate(worldPosition,getBlockState().setValue(TYPE,CompostType.READY)); sync(level); }
        }
        InteractionResult use(ServerLevel level,Player player,ItemStack stack)
        {
            if (!editable()) { player.sendOverlayMessage(Component.translatable("tfc.fabric.recovery", getBlockState().getBlock().getName())); return InteractionResult.FAIL; }
            if (player.blockPosition().equals(worldPosition)) return InteractionResult.FAIL;
            CompostType state=getBlockState().getValue(TYPE);
            if (stack.isEmpty() && player.isShiftKeyDown())
            {
                if (!inventory.get(0).isEmpty()) Block.popResource(level,worldPosition.above(),inventory.get(0).copyAndClear());
                reset(level); level.playSound(null,worldPosition,SoundEvents.COMPOSTER_EMPTY,SoundSource.BLOCKS,1,1); return InteractionResult.SUCCESS;
            }
            boolean poison=stack.is(POISON), brownItem=stack.is(BROWN_LOW)||stack.is(BROWN_MED)||stack.is(BROWN_HIGH), greenItem=stack.is(GREEN_LOW)||stack.is(GREEN_MED)||stack.is(GREEN_HIGH);
            if (!poison && (brownItem || greenItem))
            {
                boolean isBrown=brownItem; int current=isBrown?brown:green;
                if (current>=16) { player.sendOverlayMessage(Component.translatable(isBrown?"tfc.composter.too_many_browns":"tfc.composter.too_many_greens")); return InteractionResult.SUCCESS; }
                boolean high=stack.is(isBrown?BROWN_HIGH:GREEN_HIGH), medium=stack.is(isBrown?BROWN_MED:GREEN_MED);
                int amount=high?(Survival.isRotten(level,stack)?2:4):medium?2:1;
                if (isBrown) brown=Math.min(16,brown+amount); else green=Math.min(16,green+amount);
                if (!player.isCreative()) stack.shrink(1); resetCounter(level);
            }
            else if (state==CompostType.ROTTEN) { player.sendOverlayMessage(Component.translatable("tfc.composter.rotten")); return InteractionResult.SUCCESS; }
            else if (poison) { state=CompostType.ROTTEN; if (!player.isCreative()) stack.shrink(1); }
            else return InteractionResult.PASS;
            int total=green+brown, stage=total==0?0:Math.max(1,total/4);
            if (state==CompostType.ROTTEN) { int count=Math.min(green,brown)/4; inventory.set(0,count==0?ItemStack.EMPTY:new ItemStack(LFC.item("rotten_compost"),count)); }
            level.setBlockAndUpdate(worldPosition,getBlockState().setValue(TYPE,state).setValue(STAGE,stage));
            level.playSound(null,worldPosition,SoundEvents.HOE_TILL,SoundSource.BLOCKS,1,1); sync(level); return InteractionResult.SUCCESS;
        }
        Storage<ItemVariant> storage(Direction side)
        {
            if (side!=Direction.DOWN || !(level instanceof ServerLevel) || !editable() || !ComposterConfig.automation()) return null;
            return new SingleStackStorage() {
                @Override protected ItemStack getStack() { return inventory.get(0); }
                @Override protected void setStack(ItemStack value) { inventory.set(0,value); }
                @Override protected boolean canInsert(ItemVariant item) { return false; }
                @Override protected boolean canExtract(ItemVariant item) { return editable(); }
                @Override protected int getCapacity(ItemVariant item) { return 64; }
                @Override protected void onFinalCommit() { if (level instanceof ServerLevel server) { if (getBlockState().getValue(TYPE)==CompostType.READY && inventory.get(0).isEmpty()) reset(server); else sync(server); } }
            };
        }
        @Override protected void loadAdditional(ValueInput in)
        { super.loadAdditional(in); unresolved=PotterySavedInventory.load(in,"inventory",inventory); green=in.getIntOr("green",0); brown=in.getIntOr("brown",0); lastUpdateTick=in.getLongOr("tick",Integer.MIN_VALUE); playerClock=in.getBooleanOr("playerClock",false); }
        @Override protected void saveAdditional(ValueOutput out)
        { super.saveAdditional(out); if (unresolved!=null) out.store("inventory",CompoundTag.CODEC,unresolved); else ContainerHelper.saveAllItems(out,inventory); out.putInt("green",green); out.putInt("brown",brown); out.putLong("tick",lastUpdateTick); out.putBoolean("playerClock",playerClock); }
        @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() { return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this); }
        @Override public CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries) { return saveCustomOnly(registries); }
        @Override public void preRemoveSideEffects(BlockPos pos,BlockState state)
        {
            super.preRemoveSideEffects(pos,state); if (!(level instanceof ServerLevel server)) return;
            if (!editable()) { ItemStack recovery=new ItemStack(state.getBlock().asItem()); recovery.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(entityType,saveCustomOnly(server.registryAccess()))); Block.popResource(server,pos,recovery); }
            else Block.popResource(server,pos,inventory.get(0).copyAndClear());
        }
    }
}

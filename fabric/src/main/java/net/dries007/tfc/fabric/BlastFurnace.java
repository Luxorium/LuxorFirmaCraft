/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

final class BlastFurnace extends BaseEntityBlock
{
    static final TagKey<Block> INSULATION=TagKey.create(Registries.BLOCK,LFC.id("blast_furnace_insulation"));
    static final TagKey<Item> FUEL=TagKey.create(Registries.ITEM,LFC.id("blast_furnace_fuel"));
    static final TagKey<Item> TUYERES=TagKey.create(Registries.ITEM,LFC.id("blast_furnace_tuyeres"));
    static BlockEntityType<BlastFurnaceData> type;
    static void register()
    {
        Block block=LFC.block("blast_furnace",BlastFurnace::new);
        type=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("blast_furnace"),FabricBlockEntityTypeBuilder.create(BlastFurnaceData::new,block).build());
        BlastConfig.register(); BlastRecipe.register(); BlastFurnaceMenu.register();
        ItemStorage.SIDED.registerForBlockEntity(BlastFurnaceData::itemStorage,type);
        FluidStorage.SIDED.registerForBlockEntity(BlastFurnaceData::fluidStorage,type);
    }
    private BlastFurnace(Properties p) { super(p.strength(5).sound(BlockSoundSets.METAL).lightLevel(s->s.getValue(LIT)?15:0)); registerDefaultState(defaultBlockState().setValue(LIT,false)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(LIT); }
    @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s) { return new BlastFurnaceData(p,s); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return BlastConfig.get().automation(); }
    @Override protected int getAnalogOutputSignal(BlockState state,Level level,BlockPos pos,Direction side)
    {
        if(level.getBlockEntity(pos) instanceof BlastFurnaceData data && data.capacity>0 && !data.fuels.isEmpty())
            return (int)Math.clamp((long)data.fuels.size()*15/data.capacity,1,15);
        return 0;
    }
    @Override public void animateTick(BlockState state,Level level,BlockPos pos,net.minecraft.util.RandomSource random)
    {
        if(!state.getValue(LIT)) return;
        if(random.nextDouble()<.1) level.playLocalSound(pos.getX(),pos.getY(),pos.getZ(),net.minecraft.sounds.SoundEvents.BLASTFURNACE_FIRE_CRACKLE,
            net.minecraft.sounds.SoundSource.BLOCKS,.5f+random.nextFloat(),.6f+random.nextFloat()*.7f,false);
        level.addParticle(net.minecraft.core.particles.ParticleTypes.SMALL_FLAME,pos.getX()+random.nextFloat(),pos.getY()+random.nextFloat(),pos.getZ()+random.nextFloat(),0,0,0);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> actual) { return l.isClientSide()?null:createTickerHelper(actual,type,BlastFurnaceData::tick); }
    @Override protected java.util.List<ItemStack> getDrops(BlockState state,net.minecraft.world.level.storage.loot.LootParams.Builder params)
    {
        var entity=params.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY);
        return entity instanceof BlastFurnaceData data && !data.ready() ? java.util.List.of() : super.getDrops(state,params);
    }
    static boolean light(ServerLevel level,BlockPos pos) { return level.getBlockEntity(pos) instanceof BlastFurnaceData data && data.light(level); }
    static int chimney(Level level,BlockPos pos)
    {
        int limit=Math.min(BlastConfig.get().maxHeight(),Math.max(0,level.getMaxY()-pos.getY()));
        for(int height=1;height<=limit;height++)
        {
            BlockPos center=pos.above(height); BlockState middle=level.getBlockState(center);
            if(!middle.isAir() && !(middle.getBlock() instanceof ForgeMolten)) return height-1;
            for(int x=-1;x<=1;x++) for(int z=-1;z<=1;z++)
                if((x!=0 || z!=0) && !level.getBlockState(center.offset(x,0,z)).is(INSULATION)) return height-1;
        }
        return limit;
    }
    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
    {
        if(stack.is(LFC.item("firestarter")) || stack.is(LFC.item("flint_and_pyrite")) || stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE)
            || stack.is(Firepit.FIRESTART_DURABILITY) || stack.is(Firepit.FIRESTART_ITEMS)) return InteractionResult.PASS;
        if(player instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof BlastFurnaceData data) BlastFurnaceMenu.open(p,data);
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player player,BlockHitResult hit)
    { if(player instanceof ServerPlayer sp && l.getBlockEntity(p) instanceof BlastFurnaceData data) BlastFurnaceMenu.open(sp,data); return InteractionResult.SUCCESS; }
}

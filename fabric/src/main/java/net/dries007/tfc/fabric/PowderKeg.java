/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class PowderKeg extends BaseEntityBlock implements net.dries007.tfc.fabric.common.component.size.IItemSize
{
    static final BooleanProperty SEALED=BooleanProperty.create("sealed"), POWERED=BlockStateProperties.POWERED, LIT=BlockStateProperties.LIT;
    static final TagKey<net.minecraft.world.item.Item> FUEL=TagKey.create(Registries.ITEM,LFC.id("usable_in_powder_keg"));
    private static final TagKey<Block> CANNOT_BREAK=TagKey.create(Registries.BLOCK,LFC.id("explosion_proof"));
    private static final TagKey<Block> NATURAL=TagKey.create(Registries.BLOCK,LFC.id("powderkeg_breaking_blocks"));
    static BlockEntityType<PowderKegData> type;
    private static final VoxelShape CLOSED=box(1,0,1,15,16,15), OPEN=Shapes.join(CLOSED,box(2,1,2,14,16,14),BooleanOp.ONLY_FIRST);
    static void register() {
        Block block=LFC.blockOnly("powderkeg",PowderKeg::new);
        LFC.item("powderkeg",p -> VesselTooltip.item(block,p.useBlockDescriptionPrefix(),VesselTooltip::forKeg));
        type=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("powderkeg"),FabricBlockEntityTypeBuilder.create(PowderKegData::new,block).build());
        PowderKegMenu.register(); PowderKegConfig.register();
        ItemStorage.SIDED.registerForBlockEntity((data,side)-> PowderKegConfig.automation() && side==Direction.UP && data.ready() && !data.sealed() ? ContainerStorage.of(data,side) : Storage.empty(),type);
    }
    private PowderKeg(Properties p) {super(p.mapColor(MapColor.WOOD).strength(2.5f).sound(BlockSoundSets.WOOD).noOcclusion().dynamicShape());registerDefaultState(defaultBlockState().setValue(SEALED,false).setValue(POWERED,true).setValue(LIT,false));}
    @Override public net.dries007.tfc.fabric.common.component.size.Size getSize(ItemStack stack) {return net.dries007.tfc.fabric.common.component.size.Size.HUGE;}
    @Override public net.dries007.tfc.fabric.common.component.size.Weight getWeight(ItemStack stack) {return stack.has(PotteryLegacyComponents.CONTENTS)?net.dries007.tfc.fabric.common.component.size.Weight.VERY_HEAVY:net.dries007.tfc.fabric.common.component.size.Weight.HEAVY;}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {b.add(SEALED,POWERED,LIT);}
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) {return new PowderKegData(pos,state);}
    @Override protected RenderShape getRenderShape(BlockState state) {return RenderShape.MODEL;}
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> actual) {return level.isClientSide()?null:createTickerHelper(actual,type,PowderKegData::tick);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {return defaultBlockState().setValue(SEALED,ctx.getItemInHand().has(PotteryLegacyComponents.CONTENTS)).setValue(POWERED,ctx.getLevel().hasNeighborSignal(ctx.getClickedPos()));}
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext c) {return state.getValue(SEALED)?CLOSED:OPEN;}
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {return interact(state,level,pos,player,ItemStack.EMPTY);}
    @Override protected InteractionResult useItemOn(ItemStack held,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit) {
        if(held.is(LFC.item("firestarter")) || held.is(LFC.item("flint_and_pyrite")) || held.is(net.minecraft.world.item.Items.FLINT_AND_STEEL) || held.is(net.minecraft.world.item.Items.FIRE_CHARGE)) return InteractionResult.PASS;
        return interact(state,level,pos,player,held);
    }
    private static InteractionResult interact(BlockState state,Level level,BlockPos pos,Player player,ItemStack held) {
        if(!(level instanceof ServerLevel server) || !(level.getBlockEntity(pos) instanceof PowderKegData data)) return InteractionResult.SUCCESS;
        if(!data.ready()) {player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("tfc.fabric.recovery", state.getBlock().getName()));return InteractionResult.CONSUME;}
        if(held.isEmpty() && player.isShiftKeyDown()) {if(state.getValue(LIT)) data.setLit(server,false,player); else {data.seal(server,!state.getValue(SEALED));state.getSounds(level).placeSound().ifPresent(sound->level.playSound(null,pos,sound.value(),net.minecraft.sounds.SoundSource.BLOCKS,1,1));}}
        else if(player instanceof net.minecraft.server.level.ServerPlayer sp) PowderKegMenu.open(sp,data);
        return InteractionResult.SUCCESS;
    }
    static boolean light(ServerLevel level,BlockPos pos,Entity igniter) {
        BlockState state=level.getBlockState(pos); return state.getBlock() instanceof PowderKeg && state.getValue(SEALED) && level.getBlockEntity(pos) instanceof PowderKegData data && data.setLit(level,true,igniter);
    }
    @Override protected void onPlace(BlockState state,Level level,BlockPos pos,BlockState old,boolean moved) {super.onPlace(state,level,pos,old,moved); if(level instanceof ServerLevel server && state.getValue(SEALED) && level.hasNeighborSignal(pos)) light(server,pos,null);}
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,net.minecraft.world.entity.LivingEntity placer,ItemStack stack) {
        super.setPlacedBy(level,pos,state,placer,stack);
        if(level instanceof ServerLevel server && state.getValue(SEALED) && level.hasNeighborSignal(pos) && !level.getBlockState(pos).getValue(LIT)) light(server,pos,null);
    }
    @Override protected void neighborChanged(BlockState state,Level level,BlockPos pos,Block source,Orientation orientation,boolean moved) {if(level instanceof ServerLevel server && state.getValue(SEALED) && !state.getValue(LIT) && level.hasNeighborSignal(pos)) light(server,pos,null);}
    @Override public void animateTick(BlockState state,Level level,BlockPos pos,net.minecraft.util.RandomSource random) {
        if(!state.getValue(LIT)) return;
        for(int i=0,n=5+random.nextInt(3);i<n;i++) {
            double x=pos.getX()+random.nextFloat(), y=pos.getY()+.98+random.nextFloat()*.2, z=pos.getZ()+random.nextFloat();
            level.addParticle(Particles.SPARK,x,y,z,random.nextFloat()*10-5,3+random.nextFloat(),random.nextFloat()*10-5);
        }
    }
    @Override protected void onExplosionHit(BlockState state,ServerLevel level,BlockPos pos,Explosion explosion,java.util.function.BiConsumer<ItemStack,BlockPos> drops) {
        if(!state.getValue(LIT) && level.getBlockEntity(pos) instanceof PowderKegData data) data.setLit(level,true,explosion.getDirectSourceEntity());
    }
    @Override protected float getDestroyProgress(BlockState state,Player player,BlockGetter level,BlockPos pos) {return level.getBlockEntity(pos) instanceof PowderKegData data && !data.ready() ? 0 : super.getDestroyProgress(state,player,level,pos);}
    @Override public ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader level,BlockPos pos,BlockState state,boolean includeData) {
        ItemStack stack=super.getCloneItemStack(level,pos,state,includeData);
        if(state.getValue(SEALED) && level.getBlockEntity(pos) instanceof PowderKegData data) data.saveToDrop(stack,state);
        modifyWeight(stack);
        return stack;
    }
    @Override protected List<ItemStack> getDrops(BlockState state,LootParams.Builder params) {
        final List<ItemStack> drops = new ArrayList<>(super.getDrops(state, params));
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof PowderKegData data)
        {
            ContainerLoot.transfer(drops, this, () -> {
                final ItemStack stack = new ItemStack(this);
                data.saveToDrop(stack, state);
                modifyWeight(stack);
                return stack;
            });
        }
        return drops;
    }
    static int strength(int count) {return Math.min(64,(int)Math.floor(PowderKegConfig.strength()*Math.max(0,count)/12));}
    static int strength(ItemStack stack,net.minecraft.core.HolderGetter.Provider lookup) {
        if(!(stack.getItem() instanceof net.minecraft.world.item.BlockItem item) || !(item.getBlock() instanceof PowderKeg) || !stack.has(PotteryLegacyComponents.CONTENTS)) return -1;
        var content=PotteryLegacyComponents.decodeContents(stack.get(PotteryLegacyComponents.CONTENTS),lookup);
        return content.isEmpty() || content.get().items().size()>12 ? -1 : strength(content.get().items().stream().mapToInt(ItemStack::getCount).sum());
    }
    static void explode(ServerLevel level,Entity igniter,Vec3 where,int strength) {PowderKegExplosionHooks.explode(level,igniter,where,strength);}
}

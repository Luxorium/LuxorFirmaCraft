/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.ClipContext;

final class Buoy extends BaseEntityBlock
{
    private static final TagKey<Fluid> INFINITE=TagKey.create(Registries.FLUID,LFC.id("infinite_water"));
    static BlockEntityType<BuoyData> TYPE;
    static void register()
    {
        List<Block> blocks=new ArrayList<>();
        for(DyeColor dye:DyeColor.values())
        {
            String id="buoy/"+dye.getName(); Block block=LFC.blockOnly(id,Buoy::new); blocks.add(block);
            LFC.item(id,p->new BuoyItem(block,p.useBlockDescriptionPrefix()));
        }
        TYPE=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("buoy"),FabricBlockEntityTypeBuilder.create(BuoyData::new,blocks.toArray(Block[]::new)).build());
    }
    Buoy(Properties p) { super(p.strength(1).sound(BlockSoundSets.WOOD).noOcclusion()); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new BuoyData(pos,state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> type)
    { return createTickerHelper(type,TYPE,BuoyData::tick); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) { return box(6,0,6,10,10,10); }
    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos)
    { var fluid=level.getFluidState(pos.below()); return fluid.isSource() && fluid.is(INFINITE) && level.getFluidState(pos).isEmpty(); }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction direction,BlockPos otherPos,BlockState other,RandomSource random)
    { return direction==Direction.DOWN && !canSurvive(state,level,pos) ? Blocks.AIR.defaultBlockState() : state; }
    @Override protected InteractionResult useItemOn(ItemStack held,BlockState state,Level world,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
    {
        if (held.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!(world.getBlockEntity(pos) instanceof BuoyData buoy)) return InteractionResult.PASS;
        if (buoy.disconnected()) { if (world instanceof ServerLevel) buoy.release(player); return InteractionResult.SUCCESS; }
        if (!buoy.hasTrap && held.is(LFC.item("lobster_trap")) && BuoyData.canOccupy(world,pos.below()))
        { if (world instanceof ServerLevel) buoy.attach(held,player); return InteractionResult.SUCCESS; }
        if (held.is(LFC.item("rope")) && buoy.connected())
        { if (world instanceof ServerLevel) held.consume(buoy.sink(held.getCount()),player); return InteractionResult.SUCCESS; }
        return InteractionResult.PASS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level world,BlockPos pos,Player player,BlockHitResult hit)
    {
        if (!(world.getBlockEntity(pos) instanceof BuoyData buoy)) return InteractionResult.PASS;
        if (buoy.disconnected()) { if (world instanceof ServerLevel) buoy.release(player); return InteractionResult.SUCCESS; }
        if (buoy.connected() && buoy.ropes>0) { if (world instanceof ServerLevel) buoy.recall(player); return InteractionResult.SUCCESS; }
        return InteractionResult.PASS;
    }
    static final class BuoyItem extends BlockItem
    {
        BuoyItem(Block block,Properties props) { super(block,props); }
        @Override public InteractionResult use(Level level,Player player,InteractionHand hand)
        {
            var hit=getPlayerPOVHitResult(level,player,ClipContext.Fluid.SOURCE_ONLY);
            if (hit.getType()!=HitResult.Type.BLOCK) return InteractionResult.PASS;
            BlockPos source=hit.getBlockPos(),target=source.above(); ItemStack held=player.getItemInHand(hand);
            if (!level.getFluidState(source).isSource() || !level.getFluidState(source).is(INFINITE) || !level.getBlockState(target).isAir()
                || !level.mayInteract(player,source) || !player.mayUseItemAt(target,Direction.UP,held)) return InteractionResult.PASS;
            if (level instanceof ServerLevel server && server.setBlockAndUpdate(target,getBlock().defaultBlockState()))
            { held.consume(1,player); BuoyData.placeSound(server,target); }
            return InteractionResult.SUCCESS;
        }
    }
}

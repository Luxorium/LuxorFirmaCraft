/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import net.dries007.tfc.fabric.mixin.WeatherPoiTypesAccessor;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;

final class LobsterTrap extends Block implements EntityBlock,WoodWater
{
    enum TrapState implements StringRepresentable { OPEN, BAITED, CLOSED; public String getSerializedName(){return name().toLowerCase(Locale.ROOT);} }
    static final EnumProperty<TrapState> TRAP=EnumProperty.create("trap",TrapState.class);
    private static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    private static final TagKey<Item> BAIT=TagKey.create(Registries.ITEM,LFC.id("lobster_bait"));
    static BlockEntityType<LobsterTrapData> TYPE;
    static Holder<PoiType> BAITED_POI;
    static void register()
    {
        Block block=LFC.block("lobster_trap",LobsterTrap::new);
        TYPE=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("lobster_trap"),FabricBlockEntityTypeBuilder.create(LobsterTrapData::new,block).build());
        Set<BlockState> states=block.getStateDefinition().getPossibleStates().stream().filter(s->s.getValue(TRAP)==TrapState.BAITED).collect(Collectors.toUnmodifiableSet());
        BAITED_POI=Registry.registerForHolder(BuiltInRegistries.POINT_OF_INTEREST_TYPE,LFC.id("baited_lobster_trap"),new PoiType(states,0,1));
        WeatherPoiTypesAccessor.tfc$registerBlockStates(BAITED_POI,states);
    }
    LobsterTrap(Properties p) { super(p.strength(2f).sound(BlockSoundSets.METAL).noOcclusion()); registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(TRAP,TrapState.OPEN).setValue(FLUID,Content.EMPTY)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(FACING,TRAP,FLUID); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new LobsterTrapData(pos,state); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) { return defaultBlockState().setValue(FACING,ctx.getHorizontalDirection().getOpposite()).setValue(FLUID,WoodWater.of(ctx.getLevel().getFluidState(ctx.getClickedPos()))); }
    @Override protected FluidState getFluidState(BlockState state) { return WoodWater.fluid(state); }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction direction,BlockPos otherPos,BlockState other,RandomSource random)
    { FluidState fluid=getFluidState(state); if (!fluid.isEmpty()) ticks.scheduleTick(pos,fluid.getType(),fluid.getType().getTickDelay(level)); return state; }
    @Override protected BlockState rotate(BlockState state,Rotation rotation) { return state.setValue(FACING,rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state,Mirror mirror) { return state.rotate(mirror.getRotation(state.getValue(FACING))); }
    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
    {
        if (stack.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!stack.is(BAIT) || state.getValue(TRAP)!=TrapState.OPEN) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof LobsterTrapData data && data.tryBait(stack,player))
            server.playSound(null,pos,SoundEvents.BUNDLE_INSERT,SoundSource.BLOCKS,1f,1f);
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
    {
        if (state.getValue(TRAP)==TrapState.OPEN) return InteractionResult.PASS;
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof LobsterTrapData data) data.takeContents(player);
        return InteractionResult.SUCCESS;
    }
    @Override protected List<ItemStack> getDrops(BlockState state,LootParams.Builder params)
    {
        BlockEntity entity=params.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        if (!(entity instanceof LobsterTrapData data) || data.unresolved==null || data.getLevel()==null) return super.getDrops(state,params);
        ItemStack recovery=new ItemStack(this); TagValueOutput out=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,data.getLevel().registryAccess());
        data.saveCustomOnly(out); recovery.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(TYPE,out.buildResult())); return List.of(recovery);
    }
}

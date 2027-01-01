/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;

final class WoodBookshelf extends ChiseledBookShelfBlock
{
    static BlockEntityType<Data> type;
    static void register(Iterable<String> species)
    {
        final List<Block> blocks = new ArrayList<>();
        for (String wood : species)
        {
            Block shelf=LFC.block("wood/bookshelf/"+wood,WoodBookshelf::new);
            blocks.add(shelf); FlammableBlockRegistry.getDefaultInstance().add(shelf,20,30);
        }
        type=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("bookshelf"),FabricBlockEntityTypeBuilder.create(Data::new,blocks.toArray(Block[]::new)).build());
    }
    private WoodBookshelf(Properties p) { super(p.mapColor(MapColor.WOOD).strength(2,3).sound(BlockSoundSets.WOOD).ignitedByLava()); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Data(pos,state); }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
    { return unavailable(level,pos,player) ? InteractionResult.CONSUME : super.useWithoutItem(state,level,pos,player,hit); }
    @Override protected InteractionResult useItemOn(ItemStack item,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
    { return unavailable(level,pos,player) ? InteractionResult.CONSUME : super.useItemOn(item,state,level,pos,player,hand,hit); }
    private static boolean unavailable(Level level,BlockPos pos,Player player)
    {
        if (level.getBlockEntity(pos) instanceof Data data && data.unresolved!=null)
        { if (!level.isClientSide()) player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("tfc.fabric.recovery", level.getBlockState(pos).getBlock().getName())); return true; }
        return false;
    }
    @Override protected List<ItemStack> getDrops(BlockState state,LootParams.Builder params)
    {
        List<ItemStack> drops=super.getDrops(state,params);
        if(params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Data data && data.unresolved!=null && data.getLevel()!=null)
            for(ItemStack stack:drops) if(stack.is(asItem()))
            {
                var output=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,data.getLevel().registryAccess()); data.saveCustomOnly(output);
                stack.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(type,output.buildResult()));
            }
        return drops;
    }
    static final class Data extends ChiseledBookShelfBlockEntity
    {
        private CompoundTag unresolved;
        private int unresolvedLastSlot = -1;
        Data(BlockPos pos,BlockState state) { super(pos,state); }
        @Override public BlockEntityType<?> getType() { return type; }
        @Override public net.minecraft.core.Holder<net.minecraft.world.level.block.entity.BlockEntityType<?>> typeHolder() { return type.builtInRegistryHolder(); }
        @Override public boolean isValidBlockState(BlockState state) { return state.getBlock() instanceof WoodBookshelf; }
        @Override protected void loadAdditional(ValueInput input)
        {
            final var probe=NonNullList.withSize(6,ItemStack.EMPTY);
            unresolved=PotterySavedInventory.load(input,"wood_bookshelf_unknown",probe);
            unresolvedLastSlot=input.getIntOr("last_interacted_slot",-1);
            if(unresolved==null) super.loadAdditional(input);
            else getItems().clear();
        }
        @Override protected void saveAdditional(ValueOutput output)
        {
            if(unresolved==null) super.saveAdditional(output);
            else { if(unresolved.contains("Items")) output.store("Items",PotteryLegacyComponents.RAW_TAG,unresolved.get("Items")); output.putInt("last_interacted_slot",unresolvedLastSlot); }
        }
        @Override public void preRemoveSideEffects(BlockPos pos,BlockState state)
        { if(unresolved==null && level instanceof ServerLevel) super.preRemoveSideEffects(pos,state); }
    }
}

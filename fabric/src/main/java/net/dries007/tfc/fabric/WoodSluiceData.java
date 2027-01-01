/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.dries007.tfc.fabric.util.data.Deposit;

final class WoodSluiceData extends BlockEntity
{
    private static final TagKey<Fluid> WATER=TagKey.create(Registries.FLUID,LFC.id("usable_in_sluice"));
    final NonNullList<ItemStack> inventory=NonNullList.withSize(32,ItemStack.EMPTY);
    private CompoundTag unresolved;
    private int ticksRemaining;
    private String loot="",customName=""; private long lootSeed;
    WoodSluiceData(BlockPos pos,BlockState state) { super(WoodSluice.type,pos,state); }
    boolean blocked() { return unresolved!=null || !loot.isEmpty(); }
    private static boolean valid(Fluid fluid) { return fluid.builtInRegistryHolder().is(WATER); }
    static BlockPos output(BlockState state,BlockPos pos) { return pos.relative(state.getValue(WoodSluice.FACING),2).below(); }
    private static void sync(WoodSluiceData data) { data.setChanged(); if(data.level!=null) { var state=data.getBlockState(); data.level.sendBlockUpdated(data.worldPosition,state,state,Block.UPDATE_ALL); } }
    static void tick(Level level,BlockPos pos,BlockState state,WoodSluiceData data)
    {
        if(!(level instanceof ServerLevel server) || !state.getValue(WoodSluice.UPPER) || data.blocked()) return;
        Direction facing=state.getValue(WoodSluice.FACING); BlockPos input=pos.above().relative(facing.getOpposite()), out=output(state,pos);
        var in=level.getFluidState(input); var outFluid=level.getFluidState(out);
        boolean hasInput=valid(in.getType()) && !in.isSource() && in.getAmount()==1;
        boolean hasOutput=valid(outFluid.getType());
        if(hasInput && hasOutput && FluidMixing.same(in.getType(),outFluid.getType()))
        {
            if(level.getGameTime()%20==0) data.gather(server,pos);
            if(--data.ticksRemaining<=0)
            {
                data.ticksRemaining=TFCConfig.SERVER.sluiceTicks.get();
                for(int i=0;i<data.inventory.size();i++)
                {
                    ItemStack item=data.inventory.get(i); if(item.isEmpty()) continue;
                    Deposit deposit=Deposit.get(item);
                    if(deposit==null) continue; // Keep legacy inputs whose data definition is unavailable.
                    ResourceKey<LootTable> table=deposit.lootTable();
                    var registries=server.getServer().reloadableRegistries();
                    if(registries.lookup().lookupOrThrow(Registries.LOOT_TABLE).get(table).isEmpty()) continue;
                    LootParams params=new LootParams.Builder(server).withParameter(LootFlags.SLUICE,true)
                        .withParameter(LootContextParams.ORIGIN,Vec3.atCenterOf(pos)).create(LootFlags.SLUICE_CONTEXT);
                    for(ItemStack result:registries.getLootTable(table).getRandomItems(params))
                    {
                        ItemEntity drop=new ItemEntity(server,out.getX()+.5,out.getY()+1.125,out.getZ()+.5,result);
                        drop.setDeltaMovement(facing.getStepX()*.12*level.getRandom().nextFloat(),0,facing.getStepZ()*.12*level.getRandom().nextFloat()); server.addFreshEntity(drop);
                    }
                    data.inventory.set(i,ItemStack.EMPTY); server.playSound(null,pos,net.minecraft.sounds.SoundEvents.ITEM_PICKUP,net.minecraft.sounds.SoundSource.BLOCKS,1f+server.getRandom().nextFloat(),server.getRandom().nextFloat()+1f); break;
                }
                sync(data);
            }
        }
        else if(level.getGameTime()%20==0)
        {
            if(hasInput && (!hasOutput || !FluidMixing.same(in.getType(),outFluid.getType())) && level.getBlockState(out).canBeReplaced() && in.getType() instanceof FlowingFluid fluid)
                level.setBlockAndUpdate(out,fluid.getSource().createLegacyBlock());
            else if(!hasInput && hasOutput) removeOutput(level,state,pos);
        }
    }
    boolean flowing()
    {
        if(level==null || !getBlockState().getValue(WoodSluice.UPPER)) return false;
        Direction facing=getBlockState().getValue(WoodSluice.FACING);
        var input=level.getFluidState(worldPosition.above().relative(facing.getOpposite()));
        var output=level.getFluidState(output(getBlockState(),worldPosition));
        return valid(input.getType()) && !input.isSource() && input.getAmount()==1 && FluidMixing.same(input.getType(),output.getType());
    }
    private void gather(ServerLevel level,BlockPos pos)
    {
        for(ItemEntity entity:level.getEntitiesOfClass(ItemEntity.class,new AABB(-.2,.5,-.2,1.2,1.25,1.2).move(pos)))
        {
            ItemStack stack=entity.getItem(); if(stack.isEmpty() || Deposit.get(stack)==null) continue;
            for(int i=0;i<inventory.size();i++) if(inventory.get(i).isEmpty())
            {
                inventory.set(i,stack.split(1)); if(stack.isEmpty()) entity.discard(); sync(this); return;
            }
            return;
        }
    }
    static void removeOutput(Level level,BlockState state,BlockPos pos)
    {
        BlockPos out=output(state,pos); BlockState current=level.getBlockState(out);
        if(!valid(current.getFluidState().getType())) return;
        if(current.getBlock() instanceof LiquidBlock) level.setBlockAndUpdate(out,Blocks.AIR.defaultBlockState());
        else if(current.hasProperty(BlockStateProperties.WATERLOGGED)) level.setBlockAndUpdate(out,current.setValue(BlockStateProperties.WATERLOGGED,false));
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) { return saveCustomOnly(registries); }
    @Override protected void loadAdditional(ValueInput input)
    {
        super.loadAdditional(input); unresolved=PotterySavedInventory.load(input,"inventory",inventory); ticksRemaining=input.getIntOr("ticksRemaining",0);
        loot=input.getStringOr("LootTable",""); lootSeed=input.getLongOr("LootTableSeed",0); customName=input.getStringOr("CustomName","");
    }
    @Override protected void saveAdditional(ValueOutput output)
    {
        super.saveAdditional(output);
        if(unresolved!=null) output.store("inventory",CompoundTag.CODEC,unresolved);
        else { ValueOutput child=output.child("inventory"); child.putInt("Size",32); ContainerHelper.saveAllItems(child,inventory); }
        output.putInt("ticksRemaining",ticksRemaining);
        if(!loot.isEmpty()) { output.putString("LootTable",loot); if(lootSeed!=0) output.putLong("LootTableSeed",lootSeed); }
        if(!customName.isEmpty()) output.putString("CustomName",customName);
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state)
    {
        if(level instanceof ServerLevel)
        {
            if(!blocked()) for(ItemStack item:inventory) if(!item.isEmpty()) Block.popResource(level,pos,item.copyAndClear());
            else if(!state.getValue(WoodSluice.UPPER)) {
                ItemStack recovery=new ItemStack(state.getBlock()); var output=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,level.registryAccess()); saveCustomOnly(output);
                recovery.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(WoodSluice.type,output.buildResult())); Block.popResource(level,pos,recovery);
            }
        }
    }
}

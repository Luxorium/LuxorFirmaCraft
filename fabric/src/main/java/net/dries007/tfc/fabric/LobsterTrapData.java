/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Prediction;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

final class LobsterTrapData extends BlockEntity
{
    private static final TagKey<Item> JUNK=TagKey.create(Registries.ITEM,LFC.id("lobster_trap_junk"));
    private static final ResourceKey<DamageType> DAMAGE=ResourceKey.create(Registries.DAMAGE_TYPE,LFC.id("lobster_trap"));
    final NonNullList<ItemStack> items=NonNullList.withSize(6,ItemStack.EMPTY);
    CompoundTag unresolved;
    int bait;
    boolean transferring;
    LobsterTrapData(BlockPos pos,BlockState state) { super(LobsterTrap.TYPE,pos,state); }
    boolean tryBait(ItemStack stack,Player player)
    {
        if (unresolved!=null || bait>0 || items.stream().anyMatch(item->!item.isEmpty())) return false;
        bait=3; stack.consume(1,player); if (level instanceof ServerLevel server) bubbles(server,4); changed(); return true;
    }
    void takeContents(Player player)
    {
        if (unresolved!=null) return;
        boolean any=false;
        for (int i=0;i<items.size();i++)
        {
            ItemStack stack=items.set(i,ItemStack.EMPTY);
            if (!stack.isEmpty()) { player.getInventory().placeItemBackInInventory(stack,Prediction.SERVER_ONLY); any=true; }
        }
        if (!any && bait>0) { bait=0; any=true; }
        if (any) changed();
    }
    boolean canCatch() { return unresolved==null && getBlockState().getValue(LobsterTrap.TRAP)==LobsterTrap.TrapState.BAITED && items.stream().anyMatch(ItemStack::isEmpty); }
    void catchEntity(ServerLevel server,Mob mob)
    {
        if (!canCatch()) return;
        if (server.getRandom().nextFloat()<.1f)
            server.registryAccess().lookupOrThrow(Registries.ITEM).getRandomElementOf(JUNK,server.getRandom()).ifPresent(item->insert(new ItemStack(item)));
        else mob.getLootTable().ifPresent(key -> {
            var type=server.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DAMAGE);
            LootParams params=new LootParams.Builder(server).withParameter(LootContextParams.THIS_ENTITY,mob)
                .withParameter(LootContextParams.ORIGIN,mob.position()).withParameter(LootContextParams.DAMAGE_SOURCE,new DamageSource(type))
                .create(LootContextParamSets.ENTITY);
            server.getServer().reloadableRegistries().getLootTable(key).getRandomItems(params,this::insert);
        });
        bait=Math.max(0,bait-1); bubbles(server,12); mob.discard(); changed();
    }
    private void insert(ItemStack input)
    {
        for (int i=0;i<items.size() && !input.isEmpty();i++) if (items.get(i).isEmpty()) items.set(i,input.split(1));
    }
    private void bubbles(ServerLevel server,int count)
    { server.sendParticles(Particles.BUBBLE,worldPosition.getX()+.5,worldPosition.getY()+.5,worldPosition.getZ()+.5,count,.3,.3,.3,.05); }
    void changed()
    {
        setChanged(); if (level==null) return;
        boolean hasBait=bait>0, hasItems=items.stream().anyMatch(item->!item.isEmpty()), open=items.stream().anyMatch(ItemStack::isEmpty);
        LobsterTrap.TrapState trap=hasItems && (!hasBait || !open) ? LobsterTrap.TrapState.CLOSED : hasBait ? LobsterTrap.TrapState.BAITED : LobsterTrap.TrapState.OPEN;
        BlockState state=getBlockState();
        if (state.getValue(LobsterTrap.TRAP)!=trap) level.setBlockAndUpdate(worldPosition,state.setValue(LobsterTrap.TRAP,trap));
        level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_ALL);
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider lookup) { return saveCustomOnly(lookup); }
    @Override protected void loadAdditional(ValueInput in)
    { super.loadAdditional(in); unresolved=PotterySavedInventory.load(in,"inventory",items); bait=Math.max(0,in.getIntOr("bait",0)); }
    @Override protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out); out.putInt("bait",bait);
        if (unresolved!=null) out.store("inventory",CompoundTag.CODEC,unresolved);
        else { var inventory=out.child("inventory"); inventory.putInt("Size",items.size()); ContainerHelper.saveAllItems(inventory,items); }
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state)
    {
        super.preRemoveSideEffects(pos,state);
        if (level instanceof ServerLevel && unresolved==null && !transferring) for(ItemStack stack:items) if(!stack.isEmpty()) Block.popResource(level,pos,stack.copyAndClear());
    }
}

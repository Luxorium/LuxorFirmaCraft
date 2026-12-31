/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Four-slot storage with the original NeoForge inventory and shelf rotation keys. */
final class WoodStorageData extends BlockEntity
{
    final NonNullList<ItemStack> items = NonNullList.withSize(4, ItemStack.EMPTY);
    final float[] rotations = new float[4];
    boolean large;
    CompoundTag unresolved;
    private String legacyLootTable = "", customName = "";
    private long legacyLootSeed;
    boolean blocked() { return unresolved != null || !legacyLootTable.isEmpty(); }
    WoodStorageData(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
    ItemStack displayed(int slot) { return items.get(slot); }
    void changed()
    {
        setChanged();
        if (level != null) { BlockState state = getBlockState(); level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_ALL); }
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) { return saveCustomOnly(registries); }
    @Override protected void loadAdditional(ValueInput input)
    {
        super.loadAdditional(input);
        unresolved = PotterySavedInventory.load(input, "inventory", items);
        legacyLootTable = input.getStringOr("LootTable", "");
        legacyLootSeed = input.getLongOr("LootTableSeed", 0);
        customName = input.getStringOr("CustomName", "");
        large = input.getBooleanOr("isHoldingLargeItem", false);
        for (int i=0; i<4; i++) rotations[i] = input.getFloatOr("rotation" + (i+1), 0f);
    }
    @Override protected void saveAdditional(ValueOutput output)
    {
        super.saveAdditional(output);
        if (unresolved != null) output.store("inventory", CompoundTag.CODEC, unresolved);
        else { ValueOutput inventory = output.child("inventory"); inventory.putInt("Size",4); ContainerHelper.saveAllItems(inventory,items); }
        if (!legacyLootTable.isEmpty()) { output.putString("LootTable", legacyLootTable); if (legacyLootSeed != 0) output.putLong("LootTableSeed", legacyLootSeed); }
        if (!customName.isEmpty()) output.putString("CustomName", customName);
        output.putBoolean("isHoldingLargeItem", large);
        for (int i=0; i<4; i++) output.putFloat("rotation" + (i+1), rotations[i]);
    }
    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state)
    {
        super.preRemoveSideEffects(pos,state);
        if (level instanceof ServerLevel && !blocked())
            for (ItemStack stack : items) if (!stack.isEmpty()) Block.popResource(level,pos,stack.copyAndClear());
    }
}

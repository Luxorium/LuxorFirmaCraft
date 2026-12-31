/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** Five independently heated and cooked grill slots, as in the TFC grill. */
final class FirepitGrillData extends FirepitData
{
    private boolean needsClientSync = true;
    FirepitGrillData(BlockPos pos, BlockState state) { super(FirepitGrill.type, pos, state, 9); }
    @Override public void setChanged() { super.setChanged(); needsClientSync = true; }
    void flushClientSync(ServerLevel level)
    {
        if (needsClientSync && level.getGameTime() % 5 == 0)
        {
            needsClientSync = false;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries)
    {
        CompoundTag tag = super.getUpdateTag(registries);
        ListTag items = new ListTag(); var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        for (int slot = INPUT; slot < 9; slot++)
        {
            ItemStack item = inventory.getItem(slot);
            if (!item.isEmpty()) ItemStackWithSlot.CODEC.encodeStart(ops, new ItemStackWithSlot(slot, item)).result().ifPresent(items::add);
        }
        tag.put("grill_items", items);
        return tag;
    }
    @Override protected void loadAdditional(ValueInput input)
    {
        super.loadAdditional(input);
        if (input.getBooleanOr("firepit_client_sync", false))
        {
            // Do not replace a complete client view with a partially decoded packet.
            var raw = input.read("grill_items", PotteryLegacyComponents.RAW_TAG);
            var decoded = raw.flatMap(tag -> ItemStackWithSlot.CODEC.listOf().parse(
                input.lookup().createSerializationContext(NbtOps.INSTANCE), tag).result());
            if (decoded.isPresent() && decoded.get().stream().allMatch(entry -> entry.slot() >= INPUT && entry.slot() < 9)
                && decoded.get().stream().map(ItemStackWithSlot::slot).distinct().count() == decoded.get().size())
            {
                for (int slot = INPUT; slot < 9; slot++) inventory.setItem(slot, ItemStack.EMPTY);
                for (ItemStackWithSlot entry : decoded.get()) inventory.setItem(entry.slot(), entry.stack());
            }
        }
    }
    static boolean accepts(ServerLevel level, ItemStack stack)
    {
        return !stack.isEmpty() && (Metals.heat(stack) != null || stack.has(HeatComponent.TYPE)
            || Float.isFinite(Survival.cookingTemperature(stack))
            || level.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE, new FirepitHeatingRecipe.Input(stack), level).isPresent());
    }
    @Override protected void coolInstantly(ServerLevel level)
    { for (int i = INPUT; i < 9; i++) HeatComponent.setTemperature(inventory.getItem(i), level, 0); }
    @Override protected void cook(ServerLevel level)
    {
        long now = CalendarSystem.playerTicks(level);
        for (int slot = INPUT; slot < 9; slot++)
        {
            if (reserved(slot)) continue;
            ItemStack item = inventory.getItem(slot);
            if (item.isEmpty()) continue;
            HeatComponent old = item.get(HeatComponent.TYPE);
            Metals.Heat heat = Metals.heat(item);
            if (old == null && heat == null && !accepts(level, item)) continue;
            float capacity = old != null ? old.capacity(item) : heat == null || heat.capacity() <= 0 ? 1f : heat.capacity();
            float previous = old == null ? 0 : old.temperature(item, now);
            float temperature = HeatCapability.addTemp(previous, capacity, grillTemperature(), 3);
            item.set(HeatComponent.TYPE, new HeatComponent(old == null ? heat == null ? 1f : 0f : old.heatCapacity(), temperature, now));
            var input = new FirepitHeatingRecipe.Input(item);
            var recipe = level.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE, input, level).map(holder -> holder.value()).orElse(null);
            ItemStack output = ItemStack.EMPTY;
            if (recipe != null && temperature >= recipe.temperature())
            {
                // Like the original grill, discard any fluid result. A
                // fluid-only recipe therefore consumes the heated input.
                output = recipe.assemble(input);
                if (!recipe.output().item().isEmpty() && output.isEmpty()) continue; // unknown output: retain input
                if (recipe.output().chance() < 1 && level.getRandom().nextFloat() >= recipe.output().chance()) output = ItemStack.EMPTY;
                else if (!output.isEmpty())
                {
                    if (recipe.output().copyFood()) output = Survival.copyAge(level, item, output);
                    HeatComponent.setTemperature(output, level, temperature);
                    Survival.applyTrait(level, output, LFC.id("wood_grilled"));
                }
                inventory.setItem(slot, output);
                continue;
            }
            else if (recipe == null && temperature >= Survival.cookingTemperature(item)) output = Survival.cook(level, item, temperature);
            if (output.isEmpty()) continue;
            Survival.applyTrait(level, output, LFC.id("wood_grilled"));
            inventory.setItem(slot, output);
        }
    }
}

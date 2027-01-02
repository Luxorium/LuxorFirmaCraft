/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

final class ForgeBloomeryData extends BlockEntity
{
    private final List<ItemStack> inputs = new ArrayList<>();
    private List<CompoundTag> unresolved;
    private long litTick, lastTick = Integer.MIN_VALUE;
    ForgeBloomeryData(BlockPos pos, BlockState state) { super(ForgeBloomery.TYPE, pos, state); }
    private BlockPos center() { return worldPosition.relative(getBlockState().getValue(HORIZONTAL_FACING).getOpposite()); }
    private ForgeBloomRecipe recipe(ServerLevel level)
    {
        for (ItemStack stack : inputs)
            for (var holder : level.recipeAccess().getRecipes())
                if (holder.value() instanceof ForgeBloomRecipe recipe && recipe.melt(stack, level) > 0) return recipe;
        return null;
    }
    int inspectionCount() { return unresolved == null ? inputs.size() : -1; }
    ForgeBloomRecipe inspectionRecipe(ServerLevel server) { return unresolved == null ? recipe(server) : null; }
    long inspectionRemaining(ServerLevel server, ForgeBloomRecipe recipe) { return recipe.duration() - (CalendarSystem.playerTicks(server) - litTick); }

    int timerSignal()
    {
        if (!(level instanceof ServerLevel server) || unresolved != null || !getBlockState().getValue(LIT)) return 0;
        final ForgeBloomRecipe active = recipe(server);
        if (active == null || active.duration() <= 0) return 0;
        final long remaining = Math.clamp((long) active.duration() - (CalendarSystem.playerTicks(server) - litTick), 0L, (long) active.duration());
        return (int) ((remaining * 15 + active.duration() - 1) / active.duration());
    }
    boolean light(ServerLevel level)
    {
        if (unresolved != null || ForgeBloomery.capacity(level, worldPosition, getBlockState().getValue(HORIZONTAL_FACING)) <= 0) return false;
        if (getBlockState().getValue(LIT)) return true;
        if (recipe(level) == null) return false;
        litTick = CalendarSystem.playerTicks(level);
        level.setBlock(worldPosition, getBlockState().setValue(LIT, true).setValue(OPEN, false), Block.UPDATE_ALL);
        setChanged(); return true;
    }
    static void tick(Level world, BlockPos pos, BlockState state, ForgeBloomeryData data)
    {
        if (!(world instanceof ServerLevel level) || data.unresolved != null) return;
        final long now=CalendarSystem.playerTicks(level), previous=data.lastTick;
        data.lastTick=now;
        data.setChanged();
        // Calendar updates complete a finished recipe immediately, without
        // waiting for the normal twenty-game-tick bloomery maintenance pass.
        if (previous!=Integer.MIN_VALUE && now-previous!=1 && state.getValue(LIT))
        {
            final ForgeBloomRecipe skipped=data.recipe(level);
            if (skipped!=null && now-data.litTick>=skipped.duration() && data.complete(level,skipped))
                state=level.getBlockState(pos);
        }
        if (level.getGameTime() % 20 != 0) return;
        final int capacity = ForgeBloomery.capacity(level, pos, state.getValue(HORIZONTAL_FACING));
        final ForgeBloomRecipe recipe = data.recipe(level);
        if (state.getValue(LIT) && recipe == null)
        {
            for (ItemStack item : data.inputs) Block.popResource(level, pos, item);
            data.inputs.clear();
            state = state.setValue(LIT, false);
            level.setBlock(pos, state, Block.UPDATE_ALL);
            data.setChanged();
        }
        if (state.getValue(LIT) && recipe != null && CalendarSystem.playerTicks(level) - data.litTick >= recipe.duration())
        {
            if (data.complete(level, recipe)) state = level.getBlockState(pos);
        }
        boolean changed = false;
        while (data.inputs.size() > capacity)
        {
            Block.popResource(level, pos, data.inputs.remove(data.inputs.size() - 1)); changed = true;
        }
        if (changed && state.getValue(LIT)) { state = state.setValue(LIT, false); level.setBlock(pos, state, Block.UPDATE_ALL); }
        if (!state.getValue(LIT) && !(level.getBlockState(data.center()).getBlock() instanceof ForgeBloom)) data.gather(level, capacity);
        data.tower(level, state.getValue(LIT));
        if (changed || !data.inputs.isEmpty()) data.setChanged();
    }
    private void gather(ServerLevel level, int capacity)
    {
        if (inputs.size() >= capacity) return;
        final BlockPos center = center();
        final var found = level.getEntitiesOfClass(ItemEntity.class,
            AABB.encapsulatingFullBlocks(center, center.offset(1, ForgeBloomery.chimney(level, center) + 1, 1)), ItemEntity::isAlive);
        ForgeBloomRecipe selected = recipe(level);
        if (selected == null && !inputs.isEmpty())
        {
            for (ItemStack item : inputs) Block.popResource(level, worldPosition, item);
            inputs.clear(); setChanged();
        }
        if (selected == null)
            outer: for (ItemEntity entity : found) for (var holder : level.recipeAccess().getRecipes())
                if (holder.value() instanceof ForgeBloomRecipe candidate && candidate.melt(entity.getItem(), level) > 0) { selected = candidate; break outer; }
        if (selected == null) return;
        final List<ItemEntity> catalysts = new ArrayList<>(), ores = new ArrayList<>();
        for (ItemEntity entity : found)
        {
            if (selected.melt(entity.getItem(), level) > 0) ores.add(entity);
            else if (entity.getItem().getCount() >= selected.catalystAmount() && selected.catalystMatches(entity.getItem(), level)) catalysts.add(entity);
        }
        if (inputs.isEmpty() && (ores.isEmpty() || catalysts.isEmpty())) return;
        // TFC starts each pickup pass with the catalyst, including when only one slot remains.
        int oi = 0, ci = 0;
        boolean oreTurn = false;
        while (inputs.size() < capacity && (oi < ores.size() || ci < catalysts.size()))
        {
            ItemEntity entity;
            if ((oreTurn && oi < ores.size()) || ci >= catalysts.size()) entity = ores.get(oi);
            else entity = catalysts.get(ci);
            final ItemStack stack = entity.getItem();
            if (!stack.isEmpty()) { inputs.add(stack.split(1)); setChanged(); }
            if (stack.isEmpty()) { entity.discard(); if (ores.contains(entity)) oi++; else ci++; }
            else entity.setItem(stack);
            oreTurn = !oreTurn;
        }
    }
    private boolean complete(ServerLevel level, ForgeBloomRecipe recipe)
    {
        int fluid = 0, catalysts = 0;
        for (ItemStack stack : inputs) { final int amount = recipe.melt(stack, level); if (amount > 0) fluid += amount; else if (recipe.catalystMatches(stack, level)) catalysts++; }
        final int produced = Math.min(fluid / recipe.fluidAmount(), catalysts / recipe.catalystAmount());
        if (produced > 0)
        {
            ItemStack output = recipe.result().create();
            if (output.isEmpty()) return false;
            final var heating = level.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE, new FirepitHeatingRecipe.Input(output), level).map(h -> h.value()).orElse(null);
            if (heating != null)
            {
                HeatComponent.setTemperature(output, level, heating.temperature() - 1f);
                final HeatComponent heat = output.get(HeatComponent.TYPE);
                // The upstream calendar transaction completes at the actual finish tick,
                // so output naturally cools while its chunk remains unloaded.
                if (heat != null) output.set(HeatComponent.TYPE, new HeatComponent(heat.heatCapacity(), heat.lastTemperature(), litTick + recipe.duration()));
            }
            if (!level.setBlock(center(), LFC.block("bloom").defaultBlockState().setValue(ForgeBloom.LAYERS, 8), Block.UPDATE_ALL)) return false;
            if (!(level.getBlockEntity(center()) instanceof ForgeBloom.Data bloom)) return false;
            bloom.initialize(output, produced);
        }
        inputs.clear();
        level.setBlock(worldPosition, getBlockState().setValue(LIT, false), Block.UPDATE_ALL);
        clearTower(level); setChanged(); return true;
    }
    private void tower(ServerLevel level, boolean lit)
    {
        int layers = inputs.isEmpty() ? 0 : Math.clamp(4L * inputs.size() / TFCConfig.SERVER.bloomeryCapacity.get(), 1, Integer.MAX_VALUE);
        final BlockPos center = center();
        for (int y = 0, max = ForgeBloomery.maximumHeight(level, center); y < max; y++)
        {
            final BlockPos pos = center.above(y); final BlockState old = level.getBlockState(pos);
            if (layers > 0 && (old.isAir() || old.getBlock() instanceof ForgeMolten))
            {
                level.setBlock(pos, LFC.block("molten").defaultBlockState().setValue(ForgeMolten.LAYERS, Math.min(layers, 4)).setValue(LIT, lit), Block.UPDATE_ALL);
                layers -= Math.min(layers, 4);
            }
            else if (layers <= 0 && old.getBlock() instanceof ForgeMolten) level.removeBlock(pos, false);
        }
    }
    private void clearTower(ServerLevel level)
    {
        clearTower(level, center());
    }
    private static void clearTower(ServerLevel level, BlockPos center)
    {
        for (int i = 0, max = ForgeBloomery.maximumHeight(level, center); i < max; i++)
        {
            final BlockPos pos = center.above(i);
            if (level.getBlockState(pos).getBlock() instanceof ForgeMolten) level.removeBlock(pos, false);
        }
    }
    @Override protected void loadAdditional(ValueInput in)
    {
        super.loadAdditional(in); inputs.clear(); unresolved = null;
        final List<CompoundTag> raw = in.read("inputStacks", CompoundTag.CODEC.listOf()).orElse(List.of());
        final var ops = in.lookup().createSerializationContext(NbtOps.INSTANCE);
        for (CompoundTag entry : raw)
        {
            final var stack = ItemStack.CODEC.parse(ops, entry).result();
            if (stack.isEmpty()) { unresolved = raw.stream().map(CompoundTag::copy).toList(); inputs.clear(); break; }
            inputs.add(stack.get());
        }
        litTick = in.getLongOr("litTick", 0); lastTick = in.getLongOr("lastTick", Integer.MIN_VALUE);
    }
    @Override protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out); out.putLong("litTick", litTick); out.putLong("lastTick", lastTick);
        if (unresolved != null) out.store("inputStacks", CompoundTag.CODEC.listOf(), unresolved);
        else out.store("inputStacks", ItemStack.CODEC.listOf(), inputs);
    }
    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state)
    {
        super.preRemoveSideEffects(pos, state);
        if (!(level instanceof ServerLevel server)) return;
        clearTower(server, pos.relative(state.getValue(HORIZONTAL_FACING).getOpposite()));
        if (unresolved != null)
        {
            final ListTag entries = new ListTag(); for (CompoundTag raw : unresolved) entries.add(raw.copy());
            final CompoundTag tag = new CompoundTag(); tag.put("inputStacks", entries); tag.putLong("litTick", litTick); tag.putLong("lastTick", lastTick);
            final ItemStack recovery = new ItemStack(LFC.item("bloomery")); recovery.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(ForgeBloomery.TYPE, tag)); Block.popResource(level, pos, recovery); unresolved = null;
        }
        else for (ItemStack stack : inputs) Block.popResource(level, pos, stack);
        inputs.clear();
    }
}

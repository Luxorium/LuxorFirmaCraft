/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

import net.dries007.tfc.fabric.util.data.Fuel;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

class FirepitData extends BlockEntity implements BellowsConsumer
{
    static final int INPUT = 4, FIRST_OUTPUT = 5, SIZE = 7;
    final SimpleContainer inventory;
    private boolean converting;
    final SimpleContainerData meters = new SimpleContainerData(3);
    private int burnTicks, airTicks, ash, lastMaxBurnTicks;
    private float dirtiness;
    private long lastPlayerTick = -1;
    private float burnTemperature, temperature;
    private RecipeManager recipeManager;
    private FirepitHeatingRecipe cachedRecipe;
    private List<CompoundTag> unresolvedInventory = new ArrayList<>();
    private Component customName;

    Component displayName() { return customName == null ? getBlockState().getBlock().getName() : customName; }
    boolean reserved(int slot) { return FirepitInventory.reserved(unresolvedInventory, slot); }
    int ash() { return ash; }
    int takeAsh() { int result = ash; ash = 0; setChanged(); if (level instanceof ServerLevel server) net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.getOptional(net.minecraft.resources.Identifier.withDefaultNamespace("block.sand.break")).ifPresent(sound -> sound(server, worldPosition, sound)); return result; }
    static void sound(ServerLevel level, BlockPos pos, net.minecraft.sounds.SoundEvent sound) { level.playSound(null, pos, sound, SoundSource.BLOCKS, 1f + level.getRandom().nextFloat(), 1f + level.getRandom().nextFloat()); }
    static void hot(ServerLevel level, BlockPos pos) { net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.getOptional(LFC.id("item.cool")).ifPresent(sound -> sound(level, pos, sound)); }
    boolean addFuel(ItemStack stack, net.minecraft.world.entity.player.Player player)
    {
        if (!stack.is(Firepit.FUEL) || Fuel.get(stack) == null) return false;
        for (int i = 0; i < INPUT; i++) if (!reserved(i) && inventory.getItem(i).isEmpty())
        {
            inventory.setItem(i, stack.copyWithCount(1));
            if (!player.isCreative()) stack.shrink(1);
            return true;
        }
        return false;
    }
    float grillTemperature() { return temperature; }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries)
    {
        final CompoundTag tag = new CompoundTag();
        tag.putBoolean("firepit_client_sync", true);
        tag.putInt("ash", ash);
        return tag;
    }

    FirepitData(BlockPos pos, BlockState state)
    {
        this(Firepit.type, pos, state, SIZE);
    }

    FirepitData(net.minecraft.world.level.block.entity.BlockEntityType<?> type, BlockPos pos, BlockState state, int size)
    {
        super(type, pos, state);
        inventory = new SimpleContainer(size) {
            @Override public void setChanged() { super.setChanged(); FirepitData.this.setChanged(); }
        };
    }

    /** Change between devices without losing fuel, heat or unresolved legacy stacks. */
    boolean convert(ServerLevel server, Block target)
    {
        for (CompoundTag entry : unresolvedInventory)
            if (entry.getIntOr("Slot", -1) < 0 || entry.getIntOr("Slot", -1) >= INPUT) return false;
        BlockState old = getBlockState(), next = target.defaultBlockState()
            .setValue(LIT, old.getValue(LIT)).setValue(Firepit.LOGS, old.getValue(Firepit.LOGS))
            .setValue(Firepit.LOG_STAGE, old.getValue(Firepit.LOG_STAGE))
            .setValue(Firepit.SMOKE_LEVEL, old.getValue(Firepit.SMOKE_LEVEL))
            .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS,
                old.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS));
        if (old.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)
            && next.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING))
            next = next.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,
                old.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING));
        ItemStack[] saved = inventory.getItems().stream().map(ItemStack::copy).toArray(ItemStack[]::new);
        converting = true;
        if (!server.setBlock(worldPosition, next, Block.UPDATE_ALL)) { converting = false; return false; }
        if (!(server.getBlockEntity(worldPosition) instanceof FirepitData other)) return false;
        for (int slot = 0; slot < INPUT; slot++) other.inventory.setItem(slot, saved[slot]);
        for (int slot = INPUT; slot < saved.length; slot++) if (!saved[slot].isEmpty()) Block.popResource(server, worldPosition, saved[slot]);
        other.burnTicks = burnTicks; other.airTicks = airTicks; other.ash = ash; other.lastMaxBurnTicks = lastMaxBurnTicks;
        other.dirtiness = dirtiness; other.lastPlayerTick = lastPlayerTick; other.burnTemperature = burnTemperature; other.temperature = temperature;
        other.unresolvedInventory = new ArrayList<>(unresolvedInventory.stream().map(CompoundTag::copy).toList());
        other.customName = customName; other.setChanged();
        return true;
    }

    @Override
    public void intakeAir(int amount)
    {
        airTicks = Math.clamp(airTicks + amount, 0, 600);
        setChanged();
    }

    /** Takes in one piece of fuel, like the original firepit does each second. */
    boolean feed(ItemEntity entity)
    {
        final ItemStack stack = entity.getItem();
        if (stack.isEmpty()) return false;
        final Fuel fuel = Fuel.get(stack);
        if (fuel == null || fuel.duration() <= 0 || !stack.is(Firepit.FUEL)) return false;
        for (int i = 0; i < INPUT; i++)
        {
            if (!reserved(i) && inventory.getItem(i).isEmpty())
            {
                inventory.setItem(i, stack.copyWithCount(1));
                Firepit.consume(List.of(entity), 1);
                return true;
            }
        }
        return false;
    }

    private boolean hasFuelSpace()
    {
        for (int i = 0; i < INPUT; i++) if (!reserved(i) && inventory.getItem(i).isEmpty()) return true;
        return false;
    }

    private void cascadeFuel()
    {
        for (int i = 0; i < INPUT; i++) if (reserved(i)) return;
        int next = 0;
        for (int i = 0; i < INPUT; i++)
        {
            final ItemStack item = inventory.getItem(i);
            if (item.isEmpty()) continue;
            if (i != next) inventory.setItem(next, inventory.removeItemNoUpdate(i));
            next++;
        }
    }

    static int visualStage(float temperature, float burnTemperature, int burnTicks, int lastMaxBurnTicks)
    {
        int code = 256;
        if (burnTemperature >= 1f && temperature >= 1f)
        {
            final float heat = Math.min(1f, temperature / burnTemperature);
            if (heat >= 0.1f)
            {
                final float fuel = Math.min(1f, (float) burnTicks / (lastMaxBurnTicks < 1 ? 1500f : lastMaxBurnTicks));
                code = 64 * Math.round(3 * heat) + 16 * Math.round(2 * heat + fuel)
                    + 4 * Math.round(heat + 2 * fuel) + Math.round(3 * fuel);
            }
        }
        final int index = Arrays.binarySearch(Firepit.LOG_STAGE_CODES, code);
        return index >= 0 ? index : 0;
    }

    private boolean consumeFuel(boolean activeTick)
    {
        for (int i = 0; i < INPUT; ++i)
        {
            final ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) continue;
            final Fuel fuel = Fuel.get(stack);
            if (fuel == null || fuel.duration() <= 0) continue;
            inventory.removeItem(i, 1);
            burnTicks += fuel.duration();
            burnTemperature = fuel.temperature();
            if (activeTick)
            {
                lastMaxBurnTicks = fuel.duration();
                dirtiness += 1f - fuel.purity();
            }
            if (activeTick && level != null && level.getRandom().nextBoolean())
            {
                ash = Math.min(8, ash + 1);
                if (level instanceof ServerLevel server)
                    server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            }
            return true;
        }
        return false;
    }

    boolean light(ServerLevel server)
    {
        if (burnTicks > 0) return true;
        if (!consumeFuel(true)) return false;
        lastPlayerTick = CalendarSystem.playerTicks(server);
        server.setBlock(worldPosition, getBlockState().setValue(LIT, true), Block.UPDATE_ALL);
        Firepit.igniteSound(server, worldPosition);
        setChanged();
        return true;
    }

    boolean extinguish(ServerLevel server)
    {
        if (temperature <= 0) return false;
        if (getBlockState().getValue(LIT))
        {
            WorldRules.hiss(server, worldPosition);
            server.setBlockAndUpdate(worldPosition, getBlockState().setValue(LIT, false));
            burnTicks = 0; airTicks = 0; burnTemperature = 0; dirtiness = 0;
            setChanged();
        }
        return true;
    }

    static void tick(Level world, BlockPos pos, BlockState state, FirepitData pit)
    {
        if (!(world instanceof ServerLevel level)) return;
        final long now = CalendarSystem.playerTicks(level);
        int smoke = state.getValue(Firepit.SMOKE_LEVEL);
        if (level.getGameTime() % 20 == 0)
        {
            if (pit.hasFuelSpace())
                for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class,
                    new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 0.5, pos.getZ() + 1), ItemEntity::isAlive))
                    if (pit.feed(item)) break;
            if (pit.dirtiness > 0)
            {
                pit.dirtiness = Math.clamp(pit.dirtiness * 0.99f, 0f, 1f);
                pit.setChanged();
            }
            smoke = (int) Math.ceil(pit.dirtiness * 4f);
        }
        boolean lit = state.getValue(LIT);
        if (lit || pit.temperature > 0 || pit.airTicks > 0)
        {
            final boolean rain = level.isRainingAt(pos);
            final long elapsed = pit.lastPlayerTick < 0 ? 1 : Math.max(0, now - pit.lastPlayerTick);
            // Only skipped ticks use the unloaded base rate. Rain and bellows apply
            // to the current tick, as they may have changed while the chunk was away.
            long missed = Math.max(0, elapsed - 1), burnedWhileAway = 0;
            boolean exhaustedWhileAway = false;
            while (lit && missed > 0)
            {
                final int spent = (int) Math.min(missed, Math.max(0, pit.burnTicks));
                pit.burnTicks -= spent;
                burnedWhileAway += spent;
                missed -= spent;
                // Upstream loads queued fuel at the exact boundary too. Only a
                // positive unloaded remainder causes instant extinguishing/cooling.
                if (pit.burnTicks <= 0 && !pit.consumeFuel(false) && missed > 0)
                {
                    lit = false;
                    exhaustedWhileAway = true;
                }
            }
            // Pot catch-up is evaluated once over the complete unloaded burn.
            // Upstream treats fuel exhaustion differently from an ongoing burn.
            pit.catchUp(level, burnedWhileAway, exhaustedWhileAway);
            if (exhaustedWhileAway)
            {
                pit.burnTemperature = 0; pit.burnTicks = 0; pit.airTicks = 0;
                pit.dirtiness = 0; pit.coolInstantly(level);
            }
            if (lit && elapsed > 0)
            {
                if (pit.burnTicks > 0) pit.burnTicks -= rain || pit.airTicks > 0 ? 2 : 1;
                if (pit.burnTicks <= 0 && !pit.consumeFuel(true))
                {
                    lit = false;
                    pit.burnTemperature = 0;
                    pit.burnTicks = 0;
                    pit.airTicks = 0;
                    pit.dirtiness = 0;
                    sound(level, pos, SoundEvents.FIRE_EXTINGUISH);
                }
            }
            if (pit.airTicks > 0) --pit.airTicks;
            pit.temperature = HeatCapability.adjustDeviceTemp(pit.temperature, pit.burnTemperature, pit.airTicks, rain);
            if (pit.temperature > 0) pit.cook(level);
            pit.meters.set(0, (int) pit.temperature);
            pit.meters.set(1, (pit.burnTicks + 19) / 20);
            pit.meters.set(2, (pit.airTicks + 19) / 20);
            pit.setChanged();
        }
        DeviceHeat.provide(level, pos.above(), pit.temperature);
        pit.lastPlayerTick = now;
        pit.cascadeFuel();
        int logs = 0;
        for (int i = 0; i < INPUT; ++i) if (!pit.inventory.getItem(i).isEmpty()) ++logs;
        final BlockState updated = state.setValue(LIT, lit).setValue(Firepit.LOGS, Math.min(4, logs))
            .setValue(Firepit.SMOKE_LEVEL, smoke).setValue(Firepit.LOG_STAGE,
                visualStage(pit.temperature, pit.burnTemperature, pit.burnTicks, pit.lastMaxBurnTicks));
        if (updated != state) level.setBlock(pos, updated, Block.UPDATE_CLIENTS);
    }

    protected void catchUp(ServerLevel level, long ticks, boolean exhausted) {}

    protected void coolInstantly(ServerLevel level)
    {
        HeatComponent.setTemperature(inventory.getItem(INPUT), level, 0);
    }

    protected void cook(ServerLevel level)
    {
        final ItemStack input = inventory.getItem(INPUT);
        if (input.isEmpty()) return;
        final HeatComponent old = input.get(HeatComponent.TYPE);
        final Metals.Heat heat = Metals.heat(input);
        final float capacity = old != null ? old.capacity(input) : heat == null || heat.capacity() <= 0 ? 1f : heat.capacity();
        final long now = CalendarSystem.playerTicks(level);
        final float previous = old == null ? 0 : old.temperature(input, now);
        final float current = HeatCapability.addTemp(previous, capacity, temperature, 3);
        final float storedCapacity = old == null ? heat == null || heat.capacity() <= 0 ? 1f : 0f : old.heatCapacity();
        input.set(HeatComponent.TYPE, new HeatComponent(storedCapacity, current, now));

        if (Casting.canFire(input))
        {
            final ItemStack heated = Casting.fire(input, (int) current, level);
            if (heated != input) inventory.setItem(INPUT, heated);
            return;
        }
        final FirepitHeatingRecipe.Input recipeInput = new FirepitHeatingRecipe.Input(input);
        if (recipeManager != level.recipeAccess() || cachedRecipe == null || !cachedRecipe.matches(recipeInput, level))
        {
            recipeManager = level.recipeAccess();
            cachedRecipe = recipeManager.getRecipeFor(FirepitHeatingRecipe.TYPE, recipeInput, level)
                .map(holder -> holder.value()).orElse(null);
        }
        final FirepitHeatingRecipe recipe = cachedRecipe;
        if (recipe != null)
        {
            // The firepit tests the input temperature before this tick's heat
            // transfer; the grill deliberately tests it after heat transfer.
            if (previous < recipe.temperature()) return;
            final FirepitHeatingRecipe.Output output = recipe.output();
            ItemStack item = recipe.assemble(recipeInput);
            // A recipe whose declared output is not registered must not consume input.
            if (!output.item().isEmpty() && item.isEmpty()) return;
            if (!item.isEmpty() && output.chance() < 1 && level.getRandom().nextFloat() >= output.chance()) item = ItemStack.EMPTY;
            if (!item.isEmpty())
            {
                if (output.copyFood()) item = Survival.copyAge(level, input, item);
                HeatComponent.setTemperature(item, level, current);
            }
            final ItemStack[] slots = {inventory.getItem(FIRST_OUTPUT).copy(), inventory.getItem(FIRST_OUTPUT + 1).copy()};
            final boolean[] reservedSlots = {reserved(FIRST_OUTPUT), reserved(FIRST_OUTPUT + 1)};
            final ItemStack overflow = mergeOutputs(slots, item, this);
            final boolean unresolvedReceiver = reservedSlots[0] || reservedSlots[1];
            // Unknown imported stacks might have accepted this output; keep the
            // source until they can be resolved instead of guessing and losing it.
            if (unresolvedReceiver && !overflow.isEmpty()) return;
            final int amount = recipe.useDurability() && input.isDamageableItem() && input.getMaxDamage() > 0
                ? (int) (output.amount() * (1f - (float) input.getDamageValue() / input.getMaxDamage())) : output.amount();
            if (!output.fluid().isEmpty() && !(unresolvedReceiver
                ? FirepitFluidOutput.fill(slots, reservedSlots, output.fluid(), amount, current, level)
                : FirepitFluidOutput.fillPartial(slots, reservedSlots, output.fluid(), amount, current, level))) return;
            for (int i = 0; i < slots.length; i++) inventory.setItem(FIRST_OUTPUT + i, slots[i]);
            inventory.removeItem(INPUT, 1);
            if (!overflow.isEmpty()) net.minecraft.world.Containers.dropItemStack(level,worldPosition.getX(),worldPosition.getY(),worldPosition.getZ(),overflow);
            return;
        }
        // Vanilla mapped foods have no upstream TFC recipe ID of their own.
        if (BuiltInRegistries.ITEM.getKey(input.getItem()).getNamespace().equals("minecraft")
            && current >= Survival.cookingTemperature(input))
        {
            final ItemStack cooked = Survival.cook(level, input, current);
            if (!cooked.isEmpty() && merge(cooked)) inventory.removeItem(INPUT, 1);
        }
    }

    private static ItemStack mergeOutputs(ItemStack[] slots, ItemStack output, FirepitData pit)
    {
        ItemStack remaining = output.copy();
        for (int i = 0; i < slots.length && !remaining.isEmpty(); i++)
        {
            if (pit.reserved(FIRST_OUTPUT + i)) continue;
            ItemStack existing = slots[i];
            if (existing.isEmpty())
            {
                final int count = Math.min(remaining.getCount(), remaining.getMaxStackSize());
                slots[i] = remaining.copyWithCount(count);
                remaining.shrink(count);
            }
            else if (ItemStack.isSameItemSameComponents(existing, remaining))
            {
                final int count = Math.min(remaining.getCount(), existing.getMaxStackSize() - existing.getCount());
                if (count > 0) { existing.grow(count); remaining.shrink(count); }
            }
        }
        return remaining;
    }

    private int emptyOutput()
    {
        for (int i = FIRST_OUTPUT; i < SIZE; ++i) if (!reserved(i) && inventory.getItem(i).isEmpty()) return i;
        return -1;
    }

    private boolean merge(ItemStack cooked)
    {
        for (int i = FIRST_OUTPUT; i < SIZE; ++i)
        {
            final ItemStack stack = inventory.getItem(i);
            if (!reserved(i) && !stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, cooked) && stack.getCount() < stack.getMaxStackSize())
            {
                stack.grow(1);
                inventory.setChanged();
                return true;
            }
        }
        final int empty = emptyOutput();
        if (empty < 0) return false;
        inventory.setItem(empty, cooked);
        return true;
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state)
    {
        super.preRemoveSideEffects(pos, state);
        if (converting) return;
        if (level instanceof ServerLevel)
        {
            for (ItemStack stack : inventory.getItems()) if (!stack.isEmpty()) Block.popResource(level, pos, stack.copyAndClear());
            if (ash > 0) Block.popResource(level, pos, new ItemStack(LFC.item("powder/wood_ash"), ash));
            if (!unresolvedInventory.isEmpty())
            {
                final ItemStack recovery = new ItemStack(getBlockState().getBlock().asItem());
                recovery.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(getType(), FirepitInventory.salvage(unresolvedInventory)));
                if (customName != null) recovery.set(DataComponents.CUSTOM_NAME, customName);
                Block.popResource(level, pos, recovery);
                unresolvedInventory.clear();
            }
            ash = 0;
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components)
    {
        super.applyImplicitComponents(components);
        customName = components.get(DataComponents.CUSTOM_NAME);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder)
    {
        super.collectImplicitComponents(builder);
        if (customName != null) builder.set(DataComponents.CUSTOM_NAME, customName);
    }

    @Override
    protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out);
        if (customName != null) out.store("CustomName", ComponentSerialization.CODEC, customName);
        ContainerHelper.saveAllItems(out, inventory.getItems());
        FirepitInventory.save(out, unresolvedInventory);
        out.putInt("burnTicks", burnTicks);
        out.putInt("airTicks", airTicks);
        out.putInt("ash", ash);
        out.putInt("lastMaxBurnTicks", lastMaxBurnTicks);
        out.putFloat("dirtiness", dirtiness);
        out.putFloat("temperature", temperature);
        out.putFloat("burnTemperature", burnTemperature);
        out.putLong("lastPlayerTick", lastPlayerTick);
    }

    @Override
    protected void loadAdditional(ValueInput in)
    {
        super.loadAdditional(in);
        if (in.getBooleanOr("firepit_client_sync", false))
        {
            ash = Math.clamp(in.getIntOr("ash", 0), 0, 8);
            return;
        }
        customName = BlockEntity.parseCustomNameSafe(in, "CustomName");
        inventory.clearContent();
        unresolvedInventory = FirepitInventory.load(in, inventory.getItems());
        burnTicks = Math.max(0, in.getIntOr("burnTicks", 0));
        airTicks = Math.clamp(in.getIntOr("airTicks", 0), 0, 600);
        ash = Math.clamp(in.getIntOr("ash", 0), 0, 8);
        lastMaxBurnTicks = in.getIntOr("lastMaxBurnTicks", 0);
        dirtiness = in.getFloatOr("dirtiness", 0);
        temperature = in.getFloatOr("temperature", 0);
        burnTemperature = in.getFloatOr("burnTemperature", 0);
        lastPlayerTick = in.getLongOr("lastPlayerTick", -1);
    }
}

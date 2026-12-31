/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

import net.dries007.tfc.fabric.util.data.Fuel;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

final class FirepitData extends BlockEntity
{
    static final int INPUT = 4, FIRST_OUTPUT = 5, SIZE = 7;
    final SimpleContainer inventory = new SimpleContainer(SIZE)
    {
        @Override
        public void setChanged()
        {
            super.setChanged();
            FirepitData.this.setChanged();
        }
    };
    final SimpleContainerData meters = new SimpleContainerData(3);
    private int burnTicks, airTicks;
    private long lastPlayerTick = -1;
    private float burnTemperature, temperature;

    FirepitData(BlockPos pos, BlockState state)
    {
        super(Firepit.type, pos, state);
    }

    void intakeAir()
    {
        airTicks = Math.min(600, airTicks + 200);
        setChanged();
    }

    void feed(ItemEntity entity)
    {
        final ItemStack stack = entity.getItem();
        if (stack.isEmpty()) return;
        final Fuel fuel = Fuel.get(stack);
        if (fuel == null || fuel.duration() <= 0) return;
        int taken = 0;
        for (int i = 0; i < INPUT && taken < stack.getCount(); i++)
        {
            if (inventory.getItem(i).isEmpty())
            {
                inventory.setItem(i, stack.copyWithCount(1));
                taken++;
            }
        }
        if (taken > 0) Firepit.consume(List.of(entity), taken);
    }

    private boolean hasFuelSpace()
    {
        for (int i = 0; i < INPUT; i++) if (inventory.getItem(i).isEmpty()) return true;
        return false;
    }

    private boolean consumeFuel()
    {
        for (int i = 0; i < INPUT; ++i)
        {
            final ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) continue;
            final Fuel fuel = Fuel.get(stack);
            if (fuel == null || fuel.duration() <= 0) continue;
            inventory.removeItem(i, 1);
            burnTicks = fuel.duration();
            burnTemperature = fuel.temperature();
            for (int j = i; j < INPUT - 1; j++)
                inventory.setItem(j, inventory.removeItemNoUpdate(j + 1));
            return true;
        }
        return false;
    }

    boolean light(ServerLevel server)
    {
        if (getBlockState().getValue(LIT) || !consumeFuel()) return false;
        lastPlayerTick = CalendarSystem.playerTicks(server);
        server.setBlock(worldPosition, getBlockState().setValue(LIT, true), Block.UPDATE_ALL);
        Firepit.igniteSound(server, worldPosition);
        setChanged();
        return true;
    }

    static void tick(Level world, BlockPos pos, BlockState state, FirepitData pit)
    {
        if (!(world instanceof ServerLevel level)) return;
        final long now = CalendarSystem.playerTicks(level);
        if (level.getGameTime() % 20 == 0 && pit.hasFuelSpace())
        {
            for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class,
                new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 0.5, pos.getZ() + 1), ItemEntity::isAlive))
                pit.feed(item);
        }
        boolean lit = state.getValue(LIT);
        if (lit || pit.temperature > 0 || pit.airTicks > 0)
        {
            final boolean rain = level.isRainingAt(pos.above());
            final long elapsed = pit.lastPlayerTick < 0 ? 1 : Math.max(0, now - pit.lastPlayerTick);
            // Upstream onCalendarUpdate consumes stored fuel at the base rate for unloaded ticks.
            // Rain and bellows affect the current tick, not the entire time away.
            long remaining = elapsed;
            if (elapsed > 0 && (rain || pit.airTicks >= elapsed)) ++remaining;
            pit.airTicks = (int) Math.max(0, pit.airTicks - elapsed);
            while (lit && remaining > 0)
            {
                final int spent = (int) Math.min(remaining, pit.burnTicks);
                pit.burnTicks -= spent;
                remaining -= spent;
                if (pit.burnTicks == 0 && !pit.consumeFuel())
                {
                    lit = false;
                    pit.burnTemperature = 0;
                    level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1, 1);
                }
            }
            pit.lastPlayerTick = now;
            if (!lit && elapsed > 1 && remaining > 0) pit.temperature = 0;
            else pit.temperature = HeatCapability.adjustDeviceTemp(pit.temperature, pit.burnTemperature, pit.airTicks, rain);
            if (pit.temperature > 0) pit.cook(level);
            pit.meters.set(0, (int) pit.temperature);
            pit.meters.set(1, (pit.burnTicks + 19) / 20);
            pit.meters.set(2, (pit.airTicks + 19) / 20);
            pit.setChanged();
        }
        int logs = 0;
        for (int i = 0; i < INPUT; ++i) if (!pit.inventory.getItem(i).isEmpty()) ++logs;
        final BlockState updated = state.setValue(LIT, lit).setValue(Firepit.LOGS, Math.min(4, logs + (lit ? 1 : 0)));
        if (updated != state) level.setBlock(pos, updated, Block.UPDATE_CLIENTS);
    }

    private void cook(ServerLevel level)
    {
        final ItemStack input = inventory.getItem(INPUT);
        if (input.isEmpty()) return;
        final HeatComponent old = input.get(HeatComponent.TYPE);
        final Metals.Heat heat = Metals.heat(input);
        final float capacity = heat == null || heat.capacity() <= 0 ? 1f : heat.capacity();
        final float previous = old == null ? 0 : old.temperature(level.getGameTime());
        final float current = HeatCapability.addTemp(previous, capacity, temperature, 3);
        input.set(HeatComponent.TYPE, new HeatComponent(capacity, current, level.getGameTime()));

        if (Casting.canFire(input))
        {
            final ItemStack heated = Casting.fire(input, (int) current, level);
            if (heated != input) inventory.setItem(INPUT, heated);
            return;
        }
        final Metals.Melt melt = Metals.melt(input);
        if (melt != null && current >= melt.temperature())
        {
            for (int i = FIRST_OUTPUT; i < SIZE; ++i)
            {
                final ItemStack result = Casting.fill(inventory.getItem(i), melt.metal(), melt.amount(), (int) current, level);
                if (!result.isEmpty())
                {
                    inventory.setItem(i, result);
                    inventory.removeItem(INPUT, 1);
                    return;
                }
            }
            return;
        }
        final Pottery.Firing firing = Pottery.firing(input);
        if (firing != null && current >= firing.temperature())
        {
            final ItemStack result = new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(firing.output())).orElseThrow());
            if (emptyOutput() < 0) return;
            if (level.getRandom().nextFloat() < firing.chance()) inventory.setItem(emptyOutput(), result);
            inventory.removeItem(INPUT, 1);
        }
        else if (current >= Survival.cookingTemperature(input))
        {
            final ItemStack cooked = Survival.cook(level, input, current);
            if (!cooked.isEmpty() && merge(cooked)) inventory.removeItem(INPUT, 1);
        }
    }

    private int emptyOutput()
    {
        for (int i = FIRST_OUTPUT; i < SIZE; ++i) if (inventory.getItem(i).isEmpty()) return i;
        return -1;
    }

    private boolean merge(ItemStack cooked)
    {
        for (int i = FIRST_OUTPUT; i < SIZE; ++i)
        {
            final ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, cooked) && stack.getCount() < stack.getMaxStackSize())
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
        if (level instanceof ServerLevel)
            for (ItemStack stack : inventory.getItems()) if (!stack.isEmpty()) Block.popResource(level, pos, stack.copyAndClear());
    }

    @Override
    protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, inventory.getItems());
        out.putInt("burnTicks", burnTicks);
        out.putInt("airTicks", airTicks);
        out.putFloat("temperature", temperature);
        out.putFloat("burnTemperature", burnTemperature);
        out.putLong("lastPlayerTick", lastPlayerTick);
    }

    @Override
    protected void loadAdditional(ValueInput in)
    {
        super.loadAdditional(in);
        inventory.clearContent();
        ContainerHelper.loadAllItems(in, inventory.getItems());
        burnTicks = Math.max(0, in.getIntOr("burnTicks", 0));
        airTicks = Math.clamp(in.getIntOr("airTicks", 0), 0, 600);
        temperature = in.getFloatOr("temperature", 0);
        burnTemperature = in.getFloatOr("burnTemperature", 0);
        lastPlayerTick = in.getLongOr("lastPlayerTick", -1);
    }
}

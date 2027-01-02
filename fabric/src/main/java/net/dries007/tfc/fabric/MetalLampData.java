/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.dries007.tfc.fabric.util.data.LampFuel;

final class MetalLampData extends BlockEntity
{
    static final long PER_MB = FluidConstants.BUCKET / 1000;
    static long capacity() { return TFCConfig.SERVER.lampCapacity.get() * PER_MB; }
    private CompoundTag raw = new CompoundTag(), envelope = new CompoundTag();
    private boolean invalid, consuming;
    private boolean playerClock = true;
    private long tick = Long.MIN_VALUE;
    final SingleFluidStorage tank = new SingleFluidStorage() {
        @Override protected long getCapacity(FluidVariant resource) { return Math.max(amount, capacity()); }
        @Override protected boolean canInsert(FluidVariant resource) { return !invalid && LampFuel.get(resource.getFluid(), getBlockState()) != null && canEncode(resource); }
        @Override protected boolean canExtract(FluidVariant resource) { return !invalid && canEncode(resource); }
        @Override protected void onFinalCommit() { writeFluid(); setChanged(); if (!consuming) { consume(); lightAfterFill(); } if (level != null) level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock()); }
    };
    MetalLampData(BlockPos pos, BlockState state) { super(MetalLamp.type, pos, state); }
    long amount() { return invalid ? (long) raw.getIntOr("amount", 0) * PER_MB : tank.amount; }
    LampFuel fuel() { return invalid || tank.variant.isBlank() ? null : LampFuel.get(tank.variant.getFluid(), getBlockState()); }
    void reset()
    {
        if (level instanceof ServerLevel server)
        {
            tick = CalendarSystem.playerTicks(server);
            playerClock = true;
            setChanged();
        }
    }
    void lightAfterFill()
    {
        if (!(level instanceof ServerLevel) || invalid) return;
        var fuel = fuel(); var state = getBlockState();
        if (fuel != null && !state.getValue(MetalLamp.LIT) && (state.getValue(MetalLamp.POWERED) || fuel.burnRate() == -1))
        { reset(); level.setBlockAndUpdate(worldPosition, state.setValue(MetalLamp.LIT, true)); }
    }
    void consume()
    {
        if (!(level instanceof ServerLevel server) || !getBlockState().getValue(MetalLamp.LIT) || invalid) return;
        var fuel = fuel();
        if (fuel == null || tank.amount == 0) { reset(); level.setBlockAndUpdate(worldPosition, getBlockState().setValue(MetalLamp.LIT, false)); return; }
        if (fuel.burnRate() <= 0) { reset(); return; }
        final long current = CalendarSystem.playerTicks(server);
        if (!playerClock && tick != Long.MIN_VALUE)
        {
            tick = CalendarSystem.importCalendarTimer(server, tick, 0, ((tank.amount + PER_MB - 1) / PER_MB) * fuel.burnRate());
            playerClock = true;
            setChanged();
        }
        if (tick == Long.MIN_VALUE || tick > current) { reset(); return; }
        long mb = (current - tick) / fuel.burnRate();
        if (mb <= 0) return;
        long used = mb > Long.MAX_VALUE / PER_MB ? Long.MAX_VALUE : mb * PER_MB;
        consuming = true;
        try (Transaction tx = Transaction.openOuter()) { tank.extract(tank.variant, Math.min(used, tank.amount), tx); tx.commit(); }
        finally { consuming = false; }
        tick = current; setChanged();
        if (tank.amount == 0) level.setBlockAndUpdate(worldPosition, getBlockState().setValue(MetalLamp.LIT, false));
    }
    private boolean canEncode(FluidVariant variant)
    { return variant.getComponentsPatch().isEmpty() || (level != null && DataComponentPatch.CODEC.encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), variant.getComponentsPatch()).result().isPresent()); }
    private void readFluid(HolderGetter.Provider registries)
    {
        tank.variant = FluidVariant.blank(); tank.amount = 0; invalid = false;
        if (!raw.contains("id") && !raw.contains("amount") && !raw.contains("components")) return;
        var id = Identifier.tryParse(raw.getStringOr("id", "")); int mb = raw.getIntOr("amount", 0);
        var fluid = id == null ? Fluids.EMPTY : BuiltInRegistries.FLUID.getOptional(id).orElse(Fluids.EMPTY);
        if (fluid == Fluids.EMPTY || mb <= 0) { invalid = true; return; }
        DataComponentPatch patch = DataComponentPatch.EMPTY;
        if (raw.contains("components")) patch = DataComponentPatch.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), raw.get("components")).result().orElse(null);
        long droplets = raw.getLongOr("fabric_droplets", (long)mb * PER_MB);
        if (patch == null || droplets <= 0 || (droplets + PER_MB - 1) / PER_MB != mb) { invalid = true; return; }
        tank.variant = FluidVariant.of(fluid, patch); tank.amount = droplets;
    }
    private void writeFluid()
    {
        CompoundTag next = raw.copy(); next.remove("id"); next.remove("amount"); next.remove("components"); next.remove("fabric_droplets");
        if (tank.amount > 0)
        {
            next.putString("id", BuiltInRegistries.FLUID.getKey(tank.variant.getFluid()).toString());
            next.putInt("amount", (int)Math.min(Integer.MAX_VALUE, (tank.amount + PER_MB - 1) / PER_MB)); next.putLong("fabric_droplets", tank.amount);
            if (!tank.variant.getComponentsPatch().isEmpty()) next.put("components", DataComponentPatch.CODEC.encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), tank.variant.getComponentsPatch()).getOrThrow());
        }
        raw = next;
    }
    @Override protected void loadAdditional(ValueInput in)
    {
        super.loadAdditional(in); envelope = in.read("tank", CompoundTag.CODEC).orElseGet(CompoundTag::new);
        raw = envelope.getCompoundOrEmpty("Fluid").copy();
        if (raw.isEmpty() && envelope.contains("FluidName")) { raw.putString("id", envelope.getStringOr("FluidName", "")); raw.putInt("amount", envelope.getIntOr("Amount", 0)); }
        readFluid(in.lookup()); tick = in.getLongOr("tick", Long.MIN_VALUE);
        playerClock = in.getBooleanOr("playerClock", false);
    }
    @Override protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out); CompoundTag saved = envelope.copy(); saved.remove("FluidName"); saved.remove("Amount");
        if (!raw.isEmpty()) saved.put("Fluid", raw.copy()); else saved.remove("Fluid");
        out.store("tank", CompoundTag.CODEC, saved); out.putLong("tick", tick);
        out.putBoolean("playerClock", playerClock);
    }
    void copyToItem(ItemStack stack) { CompoundTag itemFluid = raw.copy(); itemFluid.remove("fabric_droplets"); MetalLampItem.setRaw(stack, itemFluid, invalid ? 0 : tank.amount); }
    void readItem(ItemStack stack)
    {
        var component = MetalLampItem.fluidComponent(); if (component == null || level == null) return;
        CompoundTag saved = stack.get(component); if (saved == null) return;
        raw = saved.copy(); var data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        if (data != null && data.copyTag().contains("tfc:jug_droplets")) raw.putLong("fabric_droplets", data.copyTag().getLongOr("tfc:jug_droplets", 0));
        readFluid(level.registryAccess()); setChanged();
    }
}

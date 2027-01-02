/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;

/** Item transactions resolve temperatures and reloadable recipes only on the authoritative server. */
final class PotteryMetalStorage implements SingleSlotStorage<FluidVariant>
{
    private static final long PER_MB = FluidConstants.BUCKET / 1000;
    private static MinecraftServer server;
    private final ContainerItemContext context;
    private final Item item;
    static void register()
    {
        ServerLifecycleEvents.SERVER_STARTED.register(value -> server = value);
        ServerLifecycleEvents.SERVER_STOPPED.register(value -> { if (server == value) server = null; });
    }
    static void registerItem(Item item)
    {
        FluidStorage.ITEM.registerForItems((stack, context) -> new PotteryMetalStorage(context, stack.getItem()), item);
    }
    private PotteryMetalStorage(ContainerItemContext context, Item item) { this.context = context; this.item = item; }
    static ServerLevel level() { return server != null && server.isSameThread() ? server.overworld() : null; }
    private ItemStack stack() { return context.getAmount() == 1 && context.getItemVariant().isOf(item) ? context.getItemVariant().toStack() : ItemStack.EMPTY; }
    private static String name(FluidVariant fluid)
    {
        if (fluid.isBlank() || !fluid.getComponentsPatch().isEmpty()) return "";
        final var id = BuiltInRegistries.FLUID.getKey(fluid.getFluid());
        final String name = MetalAlloy.fluidKey(id);
        return Metals.exists(name) ? name : "";
    }
    private static boolean migrate(ItemStack stack, ServerLevel level)
    {
        return stack.getItem() instanceof VesselItem ? VesselItem.migrate(stack, level) && VesselItem.validContents(stack)
            : stack.getItem() instanceof MoldItem && MoldItem.migrate(stack, level);
    }
    private static float temperature(ItemStack stack, Casting.Charge charge, ServerLevel level)
    {
        if (charge != null) return charge.temperature(level, level.getGameTime(), Casting.isVessel(stack));
        final HeatComponent heat = stack.get(HeatComponent.TYPE);
        return heat == null ? 0 : heat.temperature(stack, CalendarSystem.playerTicks(level));
    }
    private boolean exchange(ItemStack stack, TransactionContext tx)
    {
        return context.exchange(ItemVariant.of(stack), 1, tx) == 1;
    }
    @Override public long insert(FluidVariant resource, long maxAmount, TransactionContext tx)
    {
        StoragePreconditions.notBlankNotNegative(resource, maxAmount);
        final ServerLevel level = level();
        final ItemStack stack = stack();
        final String metal = name(resource);
        if (level == null || stack.isEmpty() || metal.isEmpty() || maxAmount < PER_MB || !migrate(stack, level)) return 0;
        final Casting.Charge old = stack.get(Casting.METAL);
        final int capacity = Casting.capacity(level, stack, metal);
        if (capacity <= 0) return 0;
        final MetalAlloy alloy = old == null ? new MetalAlloy() : old.alloy();
        final int add = alloy.fill(metal, (int) Math.min(Integer.MAX_VALUE, maxAmount / PER_MB), capacity);
        if (add == 0) return 0;
        stack.set(Casting.METAL, Casting.Charge.at(level, alloy, temperature(stack, old, level), level.getGameTime(), Casting.solidCapacity(stack)));
        return exchange(stack, tx) ? add * PER_MB : 0;
    }
    @Override public long extract(FluidVariant resource, long maxAmount, TransactionContext tx)
    {
        StoragePreconditions.notBlankNotNegative(resource, maxAmount);
        final ServerLevel level = level();
        final ItemStack stack = stack();
        if (level == null || stack.isEmpty() || maxAmount < PER_MB || !migrate(stack, level)) return 0;
        final Casting.Charge old = stack.get(Casting.METAL);
        if (old == null || !old.molten(level, level.getGameTime(), Casting.isVessel(stack)) || !name(resource).equals(old.metal(level))) return 0;
        final float heat = temperature(stack, old, level);
        final MetalAlloy alloy = old.alloy();
        final int removed = alloy.drain((int) Math.min(Integer.MAX_VALUE, maxAmount / PER_MB));
        if (removed == 0) return 0;
        if (alloy.amount() == 0)
        {
            stack.remove(Casting.METAL);
            Casting.storePotteryHeat(stack, level, heat);
        }
        else stack.set(Casting.METAL, Casting.Charge.at(level, alloy, heat, level.getGameTime(), old.solids()));
        return exchange(stack, tx) ? removed * PER_MB : 0;
    }
    @Override public boolean isResourceBlank() { return getResource().isBlank(); }
    @Override public FluidVariant getResource()
    {
        final ServerLevel level = level();
        final ItemStack stack = stack();
        if (level == null || stack.isEmpty() || !migrate(stack, level)) return FluidVariant.blank();
        final Casting.Charge charge = stack.get(Casting.METAL);
        if (charge == null) return FluidVariant.blank();
        final var id = MetalAlloy.fluidId(charge.metal(level));
        final var fluid = id == null ? Fluids.EMPTY : BuiltInRegistries.FLUID.getOptional(id).orElse(Fluids.EMPTY);
        return fluid == Fluids.EMPTY ? FluidVariant.blank() : FluidVariant.of(fluid);
    }
    @Override public long getAmount()
    {
        final ServerLevel level = level(); final ItemStack stack = stack();
        if (level == null || stack.isEmpty() || !migrate(stack, level)) return 0;
        final Casting.Charge charge = stack.get(Casting.METAL);
        return charge == null ? 0 : charge.amount() * PER_MB;
    }
    @Override public long getCapacity()
    {
        final ServerLevel level = level(); final ItemStack stack = stack();
        if (level == null || stack.isEmpty() || !migrate(stack, level)) return 0;
        final Casting.Charge charge = stack.get(Casting.METAL);
        if (Casting.isVessel(stack)) return Math.max(TFCConfig.SERVER.smallVesselCapacity.get(), charge == null ? 0 : charge.amount()) * PER_MB;
        return Math.max(charge == null ? 0 : charge.amount(), Casting.moldCapacity(stack)) * PER_MB;
    }
}

/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.dries007.tfc.fabric.util.data.LampFuel;

final class MetalLampItem extends BlockItem
{
    private static final String DROPLETS = "tfc:jug_droplets";
    MetalLampItem(Block block, Properties p) { super(block, p); }
    @SuppressWarnings("unchecked") static DataComponentType<CompoundTag> fluidComponent()
    { return (DataComponentType<CompoundTag>) BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(LFC.id("fluid")); }
    record Content(FluidVariant variant, long amount, boolean blocked) {}
    static Content content(ItemStack stack)
    {
        if (stack.isEmpty()) return new Content(FluidVariant.blank(), 0, false);
        var type = fluidComponent();
        CompoundTag raw = type == null ? null : stack.get(type);
        if (raw == null || raw.isEmpty()) return new Content(FluidVariant.blank(), 0, false);
        var id = net.minecraft.resources.Identifier.tryParse(raw.getStringOr("id", ""));
        int mb = raw.getIntOr("amount", 0);
        var fluid = id == null ? net.minecraft.world.level.material.Fluids.EMPTY : BuiltInRegistries.FLUID.getOptional(id).orElse(net.minecraft.world.level.material.Fluids.EMPTY);
        if (fluid == net.minecraft.world.level.material.Fluids.EMPTY || mb <= 0) return new Content(FluidVariant.blank(), 0, true);
        DataComponentPatch patch = DataComponentPatch.EMPTY;
        if (raw.contains("components")) patch = DataComponentPatch.CODEC.parse(NbtOps.INSTANCE, raw.get("components")).result().orElse(null);
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        long amount = data == null ? (long)mb * MetalLampData.PER_MB : data.copyTag().getLongOr(DROPLETS, (long)mb * MetalLampData.PER_MB);
        if (patch == null || amount <= 0 || (amount + MetalLampData.PER_MB - 1) / MetalLampData.PER_MB != mb) return new Content(FluidVariant.blank(), 0, true);
        return new Content(FluidVariant.of(fluid, patch), amount, false);
    }
    static boolean setRaw(ItemStack stack, CompoundTag fluid, long droplets)
    {
        var type = fluidComponent();
        if (type == null) return false;
        stack.set(type, fluid.copy());
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> { if (droplets > 0) tag.putLong(DROPLETS, droplets); else tag.remove(DROPLETS); });
        return true;
    }
    static boolean set(ItemStack stack, FluidVariant variant, long amount)
    {
        CompoundTag raw = new CompoundTag();
        if (amount > 0)
        {
            raw.putString("id", BuiltInRegistries.FLUID.getKey(variant.getFluid()).toString());
            raw.putInt("amount", (int)((amount + MetalLampData.PER_MB - 1) / MetalLampData.PER_MB));
            if (!variant.getComponentsPatch().isEmpty())
            {
                Tag patch = DataComponentPatch.CODEC.encodeStart(NbtOps.INSTANCE, variant.getComponentsPatch()).result().orElse(null);
                if (patch == null) return false;
                raw.put("components", patch);
            }
        }
        return setRaw(stack, raw, amount);
    }
    @Override public Component getName(ItemStack stack)
    {
        return !content(stack).variant().isBlank() ? Component.translatable(getDescriptionId() + ".filled") : super.getName(stack);
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, net.minecraft.world.item.component.TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag flag)
    {
        var content = content(stack);
        if (!content.variant().isBlank())
        {
            var fluid = content.variant().getFluid();
            tooltip.accept(Component.translatable("tfc.tooltip.fluid_units_and_capacity_of", (content.amount() + MetalLampData.PER_MB - 1) / MetalLampData.PER_MB, TFCConfig.CLIENT_SERVER.lampCapacity.get(),
                Component.translatable(fluid.defaultFluidState().createLegacyBlock().getBlock().getDescriptionId())));
        }
    }
    static final class Storage implements SingleSlotStorage<FluidVariant>
    {
        private final ContainerItemContext context; private final Item item;
        Storage(ContainerItemContext context, Item item) { this.context = context; this.item = item; }
        private ItemStack stack() { var v = context.getItemVariant(); return v.isOf(item) ? v.toStack() : ItemStack.EMPTY; }
        @Override public long insert(FluidVariant resource, long max, TransactionContext tx)
        {
            StoragePreconditions.notBlankNotNegative(resource, max);
            ItemStack stack = stack(); if (stack.isEmpty() || !(item instanceof MetalLampItem lamp) || LampFuel.get(resource.getFluid(), lamp.getBlock().defaultBlockState()) == null) return 0;
            var current = content(stack);
            if (current.blocked() || (!current.variant().isBlank() && !current.variant().equals(resource))) return 0;
            long added = Math.min(max, Math.max(0, MetalLampData.capacity() - current.amount()));
            return added > 0 && set(stack, resource, current.amount() + added) && context.exchange(ItemVariant.of(stack), 1, tx) == 1 ? added : 0;
        }
        @Override public long extract(FluidVariant resource, long max, TransactionContext tx)
        {
            StoragePreconditions.notBlankNotNegative(resource, max); ItemStack stack = stack(); var current = content(stack);
            if (current.blocked() || !current.variant().equals(resource)) return 0;
            long removed = Math.min(max, current.amount());
            return removed > 0 && set(stack, resource, current.amount() - removed) && context.exchange(ItemVariant.of(stack), 1, tx) == 1 ? removed : 0;
        }
        @Override public boolean isResourceBlank() { return getResource().isBlank(); }
        @Override public FluidVariant getResource() { return content(stack()).variant(); }
        @Override public long getAmount() { return content(stack()).amount(); }
        @Override public long getCapacity() { return Math.max(MetalLampData.capacity(), getAmount()); }
    }
}

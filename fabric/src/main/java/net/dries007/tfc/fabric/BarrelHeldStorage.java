/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** A transactional portable barrel tank retaining both 1.21 components and Fabric block-entity data. */
final class BarrelHeldStorage implements SingleSlotStorage<FluidVariant>
{
    private static final long PER_MB = FluidConstants.BUCKET / 1000;
    private static final TagKey<Fluid> ALLOWED = TagKey.create(Registries.FLUID, LFC.id("usable_in_barrel"));
    private static volatile MinecraftServer server;
    private final ContainerItemContext context;
    private final Item item;
    static void register(List<Item> items)
    {
        FluidStorage.ITEM.registerForItems((stack, ctx) -> new BarrelHeldStorage(ctx, stack.getItem()), items.toArray(Item[]::new));
        ServerLifecycleEvents.SERVER_STARTED.register(s -> server = s);
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> { if (server == s) server = null; });
    }
    BarrelHeldStorage(ContainerItemContext context, Item item) { this.context = context; this.item = item; }
    private ItemStack stack() { ItemVariant v = context.getItemVariant(); return v.isOf(item) ? v.toStack() : ItemStack.EMPTY; }
    private record Content(CompoundTag root, CompoundTag fluid, FluidVariant variant, long amount, ItemStack main,
                           boolean legacy, boolean locked, boolean invalid) {}
    private static Content invalid() { return new Content(new CompoundTag(), new CompoundTag(), FluidVariant.blank(), 0, ItemStack.EMPTY, false, true, true); }

    private static Optional<List<ItemStack>> decodeItems(Tag tag, net.minecraft.core.HolderGetter.Provider registries)
    { return ItemStack.OPTIONAL_CODEC.listOf().parse(registries.createSerializationContext(NbtOps.INSTANCE), tag).result(); }
    private static Optional<List<ItemStackWithSlot>> decodeSlots(Tag tag, net.minecraft.core.HolderGetter.Provider registries)
    {
        var entries = ItemStackWithSlot.CODEC.listOf().parse(registries.createSerializationContext(NbtOps.INSTANCE), tag).result();
        return entries.filter(list -> list.stream().allMatch(e -> e.isValidInContainer(3)) && list.stream().map(ItemStackWithSlot::slot).distinct().count() == list.size());
    }
    static Content read(ItemStack stack, ServerLevel level)
    {
        if (stack.isEmpty()) return invalid();
        final net.minecraft.core.HolderGetter.Provider registries = level == null
            ? net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY) : level.registryAccess();
        CompoundTag old = stack.get(Barrel.LEGACY);
        var nativeData = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        if (old != null && !old.isEmpty() && nativeData != null && !nativeData.getUnsafe().isEmpty()) return invalid();
        final boolean legacy = old != null && !old.isEmpty() || nativeData == null || nativeData.getUnsafe().isEmpty();
        CompoundTag root = legacy ? old == null ? new CompoundTag() : old.copy() : nativeData.getUnsafe().copy();
        ItemStack main = ItemStack.EMPTY;
        if (legacy)
        {
            if (root.contains("items"))
            {
                var decoded = decodeItems(root.get("items"), registries);
                if (decoded.isEmpty() || decoded.get().isEmpty()) return invalid();
                main = decoded.get().getFirst();
            }
            else if (!root.isEmpty()) return invalid();
            if (root.contains("fluid") && root.getCompound("fluid").isEmpty()) return invalid();
            if (!root.isEmpty() && !root.contains("fluid")) return invalid();
        }
        else
        {
            if (root.contains("pending_barrel_component") || root.contains("barrel_unresolved") || root.contains("barrel_excess") && root.getList("barrel_excess").isEmpty()) return invalid();
            if (root.contains("Items"))
            {
                var slots = decodeSlots(root.get("Items"), registries);
                if (slots.isEmpty()) return invalid();
                for (var slot : slots.get()) if (slot.slot() == 2) main = slot.stack();
            }
            if (root.contains("inventory"))
            {
                var oldInventory = root.getCompound("inventory");
                if (oldInventory.isEmpty()) return invalid();
                var rawItems = oldInventory.get().getCompoundOrEmpty("inventory");
                if (rawItems.contains("Items"))
                {
                    var slots = decodeSlots(rawItems.get("Items"), registries);
                    if (slots.isEmpty() || root.contains("Items") && !slots.get().isEmpty()) return invalid();
                    for (var slot : slots.get()) if (slot.slot() == 2) main = slot.stack();
                }
                if (oldInventory.get().contains("excess") && decodeItems(oldInventory.get().get("excess"), registries).isEmpty()) return invalid();
            }
            if (root.contains("barrel_excess") && decodeItems(root.get("barrel_excess"), registries).isEmpty()) return invalid();
            if (root.contains("barrel_fluid") && root.getCompound("barrel_fluid").isEmpty()) return invalid();
        }
        if (root.contains("recipeTick") && root.getLong("recipeTick").isEmpty()) return invalid();
        final boolean locked = root.getLongOr("recipeTick", -1) != -1 || root.contains("barrel_active_recipe");
        CompoundTag fluid = legacy ? root.getCompoundOrEmpty("fluid").copy() : root.contains("barrel_fluid") ? root.getCompoundOrEmpty("barrel_fluid").copy()
            : root.getCompoundOrEmpty("inventory").getCompoundOrEmpty("tank").getCompoundOrEmpty("Fluid").copy();
        if (!fluid.contains("id") && !fluid.contains("amount") && !fluid.contains("components")) return new Content(root, fluid, FluidVariant.blank(), 0, main, legacy, locked, false);
        Identifier id = Identifier.tryParse(fluid.getStringOr("id", "")); int mb = fluid.getIntOr("amount", 0);
        Fluid f = id == null ? Fluids.EMPTY : BuiltInRegistries.FLUID.getOptional(id).orElse(Fluids.EMPTY);
        if (f == Fluids.EMPTY || mb <= 0) return invalid();
        DataComponentPatch patch = DataComponentPatch.EMPTY;
        if (fluid.contains("components"))
        {
            patch = DataComponentPatch.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), fluid.get("components")).result().orElse(null);
            if (patch == null) return invalid();
        }
        long amount = fluid.getLongOr("fabric_droplets", (long) mb * PER_MB);
        if (amount <= 0 || amount / PER_MB + (amount % PER_MB == 0 ? 0 : 1) != mb) return invalid();
        return new Content(root, fluid, FluidVariant.of(f, patch), amount, main, legacy, locked, false);
    }
    private static ServerLevel world() { MinecraftServer s = server; return s == null ? null : s.overworld(); }
    private static boolean write(ItemStack stack, Content content, FluidVariant variant, long amount, boolean inserting, ServerLevel level)
    {
        CompoundTag root = content.root.copy(), fluid = content.fluid.copy();
        fluid.remove("id"); fluid.remove("amount"); fluid.remove("components"); fluid.remove("fabric_droplets");
        if (amount > 0)
        {
            fluid.putString("id", BuiltInRegistries.FLUID.getKey(variant.getFluid()).toString());
            fluid.putInt("amount", (int) Math.min(Integer.MAX_VALUE, (amount + PER_MB - 1) / PER_MB));
            fluid.putLong("fabric_droplets", amount);
            if (!variant.getComponentsPatch().isEmpty())
            {
                Tag components = DataComponentPatch.CODEC.encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), variant.getComponentsPatch()).result().orElse(null);
                if (components == null) return false;
                fluid.put("components", components);
            }
        }
        long now = CalendarSystem.playerTicks(level);
        if (inserting)
        {
            root.putLong("sealedTick", now);
            var recipe = BarrelRecipes.find(content.main, variant, amount - content.amount, level);
            if (recipe != null) root.putLong("recipeTick", now);
        }
        if (content.legacy)
        {
            if (!root.contains("items")) { ListTag items = new ListTag(); for (int i=0;i<3;i++) items.add(new CompoundTag()); root.put("items", items); }
            root.put("fluid", fluid); stack.set(Barrel.LEGACY, root);
        }
        else
        {
            root.put("barrel_fluid", fluid);
            stack.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(Barrel.type, root));
        }
        var state = stack.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY);
        stack.set(DataComponents.BLOCK_STATE, state.with(Barrel.SEALED, true));
        stack.set(DataComponents.MAX_STACK_SIZE, 1);
        return true;
    }
    @Override public long insert(FluidVariant v, long max, TransactionContext tx)
    {
        StoragePreconditions.notBlankNotNegative(v, max); ServerLevel level = world(); ItemStack s = stack(); Content c = read(s, level);
        if (level == null || c.invalid || c.locked || !v.getFluid().builtInRegistryHolder().is(ALLOWED) || !c.variant.isBlank() && !c.variant.equals(v)) return 0;
        long n = Math.min(max, Math.max(0, BarrelData.capacity() - c.amount));
        return n > 0 && write(s,c,v,c.amount+n,true,level) && context.exchange(ItemVariant.of(s), 1, tx)==1 ? n : 0;
    }
    @Override public long extract(FluidVariant v, long max, TransactionContext tx)
    {
        StoragePreconditions.notBlankNotNegative(v, max); ServerLevel level = world(); ItemStack s = stack(); Content c = read(s, level);
        if (level == null || c.invalid || c.locked || !c.variant.equals(v)) return 0;
        long n = Math.min(max, c.amount);
        return n > 0 && write(s,c,v,c.amount-n,false,level) && context.exchange(ItemVariant.of(s), 1, tx)==1 ? n : 0;
    }
    private Content current() { return read(stack(), world()); }
    @Override public boolean isResourceBlank() { return getResource().isBlank(); }
    @Override public FluidVariant getResource() { return current().variant; }
    @Override public long getAmount() { return current().amount; }
    @Override public long getCapacity() { return Math.max(BarrelData.capacity(), getAmount()); }
}

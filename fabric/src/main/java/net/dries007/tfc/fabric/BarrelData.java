/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

final class BarrelData extends BlockEntity implements MenuProvider
{
    static final long PER_MB = FluidConstants.BUCKET / 1000;
    static long capacity() { return TFCConfig.SERVER.barrelCapacity.get() * PER_MB; }
    private static final TagKey<Fluid> ALLOWED = TagKey.create(Registries.FLUID, LFC.id("usable_in_barrel"));
    final SimpleContainer inventory = new SimpleContainer(9) {
        @Override public void setChanged() { super.setChanged(); BarrelData.this.setChanged(); }
    };
    private final List<ItemStack> excess = new ArrayList<>();
    private final List<CompoundTag> unresolved = new ArrayList<>(), unresolvedExcess = new ArrayList<>();
    private CompoundTag rawFluid = new CompoundTag(), archivedLegacy = new CompoundTag(), archivedItem = new CompoundTag(), pendingItem;
    private boolean invalidFluid;
    private long lastUpdateTick = Integer.MIN_VALUE, sealedTick, recipeTick = -1;
    private int recipeSoundCooldown;
    private Identifier activeRecipe;
    private FluidVariant clientFluid = FluidVariant.blank();
    private Identifier clientRecipe;
    private long clientSealDate;
    private int clientMonthLength;
    private long clientRevision;
    @Override public void setChanged() { super.setChanged(); clientRevision++; }
    long clientRevision() { return clientRevision; }
    FluidVariant clientFluid() { return clientFluid; }
    Identifier clientRecipe() { return clientRecipe; }
    CalendarDate clientSealDate() { return clientMonthLength > 0 ? new CalendarDate(clientSealDate, clientMonthLength) : null; }

    CompoundTag menuView(HolderGetter.Provider registries)
    {
        final CompoundTag tag = new CompoundTag();
        tag.putBoolean("barrel_menu_view", true);
        if (!tank.variant.isBlank()) FluidVariant.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), tank.variant)
            .result().ifPresent(value -> tag.put("fluid", value));
        if (sealed() && level instanceof ServerLevel server)
        {
            final BarrelRecipes.Recipe recipe = BarrelRecipes.findById(activeRecipe);
            if (recipe != null && recipe.id() != null) tag.putString("recipe", recipe.id().toString());
            final CalendarDate now = CalendarSystem.now(server);
            final float rate = server.getServer().clockManager().getInstance(server.registryAccess().getOrThrow(net.minecraft.world.clock.WorldClocks.OVERWORLD)).rate();
            try
            {
                final long delta = Math.subtractExact(sealedTick, CalendarSystem.playerTicks(server));
                final long ticks = Math.addExact(now.ticks(), CalendarMath.scale(delta, Float.isFinite(rate) && rate > 0 ? rate : 1f, false));
                tag.putLong("seal_date", ticks);
                tag.putInt("month_length", now.daysInMonth());
            }
            catch (ArithmeticException ignored) {}
        }
        return tag;
    }
    private void loadMenuView(ValueInput in)
    {
        clientFluid = in.read("fluid", PotteryLegacyComponents.RAW_TAG).flatMap(tag ->
            FluidVariant.CODEC.parse(in.lookup().createSerializationContext(NbtOps.INSTANCE), tag).result()).orElse(FluidVariant.blank());
        clientRecipe = Identifier.tryParse(in.getStringOr("recipe", ""));
        clientMonthLength = Math.clamp(in.getIntOr("month_length", 0), 0, 1000);
        clientSealDate = in.getLongOr("seal_date", 0);
    }
    final SingleFluidStorage tank = new SingleFluidStorage() {
        @Override protected long getCapacity(FluidVariant resource) { return Math.max(capacity(), amount); }
        @Override protected boolean canInsert(FluidVariant resource) { return canInteract() && !sealed() && resource.getFluid().builtInRegistryHolder().is(ALLOWED) && canEncode(resource); }
        @Override protected boolean canExtract(FluidVariant resource) { return canInteract() && !sealed() && canEncode(resource); }
        @Override protected void onFinalCommit() { writeFluid(); setChanged(); }
    };

    BarrelData(BlockPos pos, BlockState state) { super(Barrel.type, pos, state); }
    /** What players see inside. They are told when it changes. */
    private Object shown;
    private void show(ServerLevel level)
    {
        final Object now = List.of(tank.variant, tank.amount / PER_MB, inventory.getItem(2).getItem());
        if (now.equals(shown)) return;
        shown = now;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() { return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries)
    {
        return saveCustomOnly(registries);
    }

    boolean sealed() { return getBlockState().getValue(Barrel.SEALED); }
    boolean canInteract() { return !invalidFluid && unresolved.isEmpty() && unresolvedExcess.isEmpty() && pendingItem == null; }
    static boolean validItem(int slot, ItemStack stack)
    {
        if (slot == 0) return net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext.withConstant(stack)
            .find(net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.ITEM) != null;
        if (slot == 2)
        {
            final var size = net.dries007.tfc.fabric.common.component.size.ItemSizeManager.get(stack);
            return size.getSize(stack).isSmallerThan(net.dries007.tfc.fabric.common.component.size.Size.HUGE)
                || size.getWeight(stack).isSmallerThan(net.dries007.tfc.fabric.common.component.size.Weight.VERY_HEAVY);
        }
        return slot == 1;
    }

    Storage<FluidVariant> fluidStorage(Direction side)
    {
        if (side != null && !TFCConfig.SERVER.barrelEnableAutomation.get()) return null;
        final Direction facing = getBlockState().getValue(Barrel.FACING);
        final boolean insert = side == null || (facing == Direction.UP ? side == Direction.UP : side == facing.getOpposite());
        final boolean extract = side == null || (facing == Direction.UP ? side != Direction.UP : side == facing);
        return new SingleSlotStorage<>() {
            @Override public long insert(FluidVariant resource, long amount, TransactionContext tx) { return insert ? tank.insert(resource, amount, tx) : 0; }
            @Override public long extract(FluidVariant resource, long amount, TransactionContext tx) { return extract ? tank.extract(resource, amount, tx) : 0; }
            @Override public boolean isResourceBlank() { return tank.isResourceBlank(); }
            @Override public FluidVariant getResource() { return tank.getResource(); }
            @Override public long getAmount() { return tank.getAmount(); }
            @Override public long getCapacity() { return Math.max(capacity(), tank.getAmount()); }
        };
    }

    static void tick(Level world, BlockPos pos, BlockState state, BarrelData data)
    {
        if (!(world instanceof ServerLevel server)) return;
        if (data.recipeSoundCooldown > 0) data.recipeSoundCooldown--;
        if (data.pendingItem != null) data.importItem(data.pendingItem, server);
        if (data.canInteract() && data.inventory.getItem(2).isEmpty() && !data.excess.isEmpty())
        {
            data.inventory.setItem(2, data.excess.remove(0));
            data.setChanged();
        }
        if (data.canInteract() && !data.sealed() && !data.excess.isEmpty() && server.getGameTime() % 5 == 0) BarrelFluidSlots.transfer(data);
        if (data.canInteract() && data.excess.isEmpty())
        {
            if (!BarrelMixSlots.mix(data, 2) && !BarrelMixSlots.mix(data, 0) && !data.sealed() && server.getGameTime() % 5 == 0)
                BarrelFluidSlots.transfer(data);
            final BarrelRecipes.Recipe instant = BarrelRecipes.findInstant(data.inventory.getItem(2), data.tank.variant, data.tank.amount, server);
            if (instant != null && data.applyRecipe(instant, server))
            {
                data.playRecipeSound(server, instant, true);
                data.setChanged();
            }
        }
        if (!data.sealed() && data.canInteract() && state.getValue(Barrel.FACING) == Direction.UP && server.getGameTime() % 20 == 0) data.gather(server, pos);
        if (!data.sealed() && data.canInteract() && state.getValue(Barrel.FACING) == Direction.UP
            && server.getGameTime() % 4 == 0 && server.isRainingAt(pos.above()))
        {
            try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter())
            {
                if (data.tank.insert(FluidVariant.of(Fluids.WATER), PER_MB, tx) > 0) tx.commit();
            }
        }
        if (!data.sealed() && data.canInteract() && state.getValue(Barrel.FACING) != Direction.UP)
            data.pour(server, pos, state.getValue(Barrel.FACING));
        if (data.sealed() && data.canInteract()) data.treat(server);
        data.lastUpdateTick = CalendarSystem.playerTicks(server);
        data.show(server);
    }

    /** Items dropped into an open upright barrel go into its item slot, one at a time, until one does not fit. */
    private void gather(ServerLevel server, BlockPos pos)
    {
        for (var entity : server.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
            new net.minecraft.world.phys.AABB(.25, .0625, .25, .75, .9375, .75).move(pos), net.minecraft.world.entity.Entity::isAlive))
        {
            final ItemStack found = entity.getItem().copy();
            if (found.isEmpty() || !validItem(2, found)) continue;
            final ItemStack held = inventory.getItem(2);
            if (!held.isEmpty() && !ItemStack.isSameItemSameComponents(held, found)) return;
            final int moved = Math.min(found.getCount(), found.getMaxStackSize() - held.getCount());
            if (moved <= 0) return;
            inventory.setItem(2, found.copyWithCount(held.getCount() + moved));
            found.shrink(moved);
            if (!found.isEmpty()) { entity.setItem(found); return; }
            entity.discard();
        }
    }

    /** Waiting overflow items keep every sealed recipe from starting. */
    private BarrelRecipes.Recipe findSealed(ServerLevel server)
    {
        return excess.isEmpty() ? BarrelRecipes.find(inventory.getItem(2), tank.variant, tank.amount, server) : null;
    }

    private void pour(ServerLevel server, BlockPos pos, Direction facing)
    {
        if (tank.amount < PER_MB) return;
        final BlockPos faucet = pos.relative(facing), destination = faucet.below();
        if (server.getChunkSource().getChunkNow(faucet.getX() >> 4, faucet.getZ() >> 4) == null
            || server.getChunkSource().getChunkNow(destination.getX() >> 4, destination.getZ() >> 4) == null
            || !server.getBlockState(faucet).isAir()) return;
        final var receiver = net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.SIDED.find(server, destination, Direction.UP);
        if (receiver == null) return;
        final Fluid pouring = tank.variant.getFluid();
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter())
        {
            if (net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil.move(tank, receiver, ignored -> true, PER_MB, tx) == PER_MB)
            {
                tx.commit();
                if (server.getGameTime() % 12 == 0)
                {
                    TFCSounds.BARREL_DRIP.play(server, pos);
                    server.sendParticles(new Particles.FluidOption(Particles.BARREL_DRIP, pouring), pos.getX() + .5f + facing.getStepX() * .6,
                        pos.getY() + .125f, pos.getZ() + .5f + facing.getStepZ() * .6, 1, 0, 0, 0, 1);
                }
            }
        }
    }

    void sealChanged(boolean sealed)
    {
        if (!(level instanceof ServerLevel server)) return;
        (sealed ? TFCSounds.CLOSE_BARREL : TFCSounds.OPEN_BARREL).play(server, worldPosition);
        final BarrelRecipes.Recipe existing = activeRecipe == null
            ? findSealed(server)
            : BarrelRecipes.findById(activeRecipe);
        sealedTick = sealed ? CalendarSystem.playerTicks(server) : 0;
        if (sealed)
        {
            for (int slot = 0; slot < 2; slot++)
            {
                final ItemStack stack = inventory.removeItemNoUpdate(slot);
                if (!stack.isEmpty()) net.minecraft.world.level.block.Block.popResource(server, worldPosition, stack);
            }
            final BarrelRecipes.Recipe recipe = findSealed(server);
            recipeTick = recipe == null ? -1 : sealedTick;
            activeRecipe = recipe == null ? null : recipe.id();
            if (recipe != null && recipe.onSeal() != null) applyModifier(recipe.onSeal(), server);
        }
        else
        {
            if (existing != null && existing.onUnseal() != null) applyModifier(existing.onUnseal(), server);
            recipeTick = -1;
            activeRecipe = null;
        }
        setChanged();
    }

    private void applyModifier(RecipeOutput modifier, ServerLevel server)
    {
        final ItemStack result = modifier.applyStack(inventory.getItem(2), server);
        inventory.setItem(2, ItemStack.EMPTY);
        addOutput(result);
    }

    void addMixedResult(ItemStack result) { addOutput(result); setChanged(); }

    private void addOutput(ItemStack result)
    {
        int count = result.getCount();
        while (count > 0)
        {
            final int part = Math.min(count, result.getMaxStackSize());
            if (part <= 0) throw new IllegalStateException("Invalid barrel output stack size");
            final ItemStack stack = result.copyWithCount(part);
            if (inventory.getItem(2).isEmpty()) inventory.setItem(2, stack);
            else excess.add(stack);
            count -= part;
        }
    }

    record Inspection(BarrelRecipes.Recipe recipe, long sealed, long remaining) {}
    Inspection inspection(ServerLevel server)
    {
        if (!sealed() || !canInteract() || recipeTick < 0) return null;
        BarrelRecipes.Recipe recipe = BarrelRecipes.findById(activeRecipe);
        if (recipe == null) recipe = findSealed(server);
        if (recipe == null || recipe.duration() <= 0) return null;
        return new Inspection(recipe, sealedTick, recipe.duration() - (CalendarSystem.playerTicks(server) - recipeTick));
    }

    int timerSignal()
    {
        if (!sealed() || !canInteract() || !(level instanceof ServerLevel server) || recipeTick < 0) return 0;
        BarrelRecipes.Recipe recipe = BarrelRecipes.findById(activeRecipe);
        if (recipe == null) recipe = findSealed(server);
        if (recipe == null || recipe.duration() <= 0) return 0;
        long remaining = Math.clamp((long) recipe.duration() - (CalendarSystem.playerTicks(server) - recipeTick), 0L, (long) recipe.duration());
        return (int) ((remaining * 15 + recipe.duration() - 1) / recipe.duration());
    }

    private void treat(ServerLevel server)
    {
        if (!excess.isEmpty()) return;
        final long now = CalendarSystem.playerTicks(server);
        BarrelRecipes.Recipe recipe = BarrelRecipes.findById(activeRecipe);
        if (recipe == null && activeRecipe == null && recipeTick >= 0 && recipeTick < now)
        {
            // Older sealed barrels have a start time but no saved recipe ID.
            recipe = CalendarSystem.inPast(now - recipeTick, () -> findSealed(server));
            if (recipe != null) activeRecipe = recipe.id();
        }
        if (recipe == null || recipe.instant() || recipeTick < 0)
        {
            final BarrelRecipes.Recipe next = findSealed(server);
            if (next == null)
            {
                if (activeRecipe != null || recipeTick != -1)
                {
                    activeRecipe = null;
                    recipeTick = -1;
                    setChanged();
                }
                return;
            }
            activeRecipe = next.id();
            recipeTick = now;
            if (next.onSeal() != null) applyModifier(next.onSeal(), server);
            setChanged();
            return;
        }

        // A long absence can span several treatments. Date both the freshness
        // check and its result at completion. Limit cyclic pack recipes per tick.
        for (int step = 0; step < 32 && recipe != null && recipe.duration() > 0; step++)
        {
            if (now - recipeTick <= recipe.duration()) return;
            final long completed = recipeTick + recipe.duration();
            final long offset = now - completed;
            final BarrelRecipes.Recipe finished = recipe;
            if (!CalendarSystem.inPast(offset == 1 ? 0 : offset, () -> finish(finished, completed, server))) return;
            if (step == 0) playRecipeSound(server, finished, false);
            recipe = BarrelRecipes.findById(activeRecipe);
        }
    }

    private boolean finish(BarrelRecipes.Recipe recipe, long completed, ServerLevel server)
    {
        if (!recipe.matches(inventory.getItem(2), tank.variant, tank.amount, server))
        {
            activeRecipe = null;
            recipeTick = -1;
            setChanged();
            return false;
        }
        if (!applyRecipe(recipe, server)) return false;
        final BarrelRecipes.Recipe next = findSealed(server);
        recipeTick = next == null ? -1 : completed;
        activeRecipe = next == null ? null : next.id();
        if (next != null && next.onSeal() != null) applyModifier(next.onSeal(), server);
        setChanged();
        return true;
    }

    void playRecipeSound(ServerLevel server, BarrelRecipes.Recipe recipe, boolean cooldown)
    {
        if (cooldown && recipeSoundCooldown > 0) return;
        DeviceSounds.play(server, worldPosition, recipe.sound());
        if (cooldown)
        {
            recipeSoundCooldown = 5;
            if (recipe.sound().equals(net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH.location()))
            {
                final var random = server.getRandom();
                for (var particle : List.of(Particles.BUBBLE, Particles.STEAM))
                    server.sendParticles(particle, worldPosition.getX() + .5 + random.nextFloat() * .375 - .1875, worldPosition.getY() + 15f / 16f,
                        worldPosition.getZ() + .5 + random.nextFloat() * .375 - .1875, 6, 0, 0, 0, 1);
            }
        }
    }

    private boolean applyRecipe(BarrelRecipes.Recipe recipe, ServerLevel server)
    {
        final ItemStack input = inventory.getItem(2);
        long multiplier = tank.amount / recipe.inputFluid();
        if (recipe.inputItems() > 0) multiplier = Math.min(multiplier, input.getCount() / recipe.inputItems());
        final Fluid outputFluid = recipe.resultFluid();
        final FluidVariant outputVariant = outputFluid == null ? tank.variant : FluidVariant.of(outputFluid);
        if (!canEncode(outputVariant)) return false;
        if (outputFluid != null)
        {
            final long available = capacity() - (outputVariant.equals(tank.variant) ? tank.amount : 0);
            multiplier = Math.min(multiplier, Math.max(0, available) / recipe.outputFluidAmount());
        }
        if (multiplier <= 0) return false;
        final ItemStack output = recipe.outputItem() == null ? ItemStack.EMPTY : recipe.outputItem().apply(input, server);
        final long resultCount = multiplier * (long) output.getCount();
        if (resultCount > 640_000L) return false;
        final ItemStack remaining = input.copy();
        if (recipe.inputItems() > 0) remaining.shrink((int) (multiplier * recipe.inputItems()));
        inventory.setItem(2, ItemStack.EMPTY);
        if (!output.isEmpty()) addOutput(output.copyWithCount((int) resultCount));
        addOutput(remaining);
        if (outputFluid == null) tank.amount -= multiplier * recipe.inputFluid();
        else
        {
            final long prior = outputVariant.equals(tank.variant) ? tank.amount : 0;
            tank.variant = outputVariant;
            tank.amount = prior + multiplier * recipe.outputFluidAmount();
        }
        if (tank.amount == 0) tank.variant = FluidVariant.blank();
        writeFluid();
        return true;
    }

    @Override public Component getDisplayName() { return Component.translatable("tfc.block_entity.barrel"); }
    /** An open barrel drops its items and spills its fluid. A sealed one, or one holding data this build cannot read, stays whole. */
    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state)
    {
        super.preRemoveSideEffects(pos, state);
        if (!(level instanceof ServerLevel server) || state.getValue(Barrel.SEALED) || !canInteract()) return;
        net.minecraft.world.Containers.dropContents(server, pos, inventory);
        for (ItemStack stack : excess) net.minecraft.world.level.block.Block.popResource(server, pos, stack);
        excess.clear();
        if (tank.isResourceBlank() || tank.amount <= 0) return;
        final var random = server.getRandom();
        final var box = state.getShape(server, pos).bounds();
        final double fill = Math.min(1, (double) tank.amount / Math.max(1L, capacity()));
        server.playSound(null, pos, net.minecraft.sounds.SoundEvents.PLAYER_SPLASH, net.minecraft.sounds.SoundSource.BLOCKS, 1, 0.9f + random.nextFloat() * 0.2f);
        for (int i = 0; i < Math.ceil(25 * fill); i++)
            server.sendParticles(new Particles.FluidOption(Particles.BARREL_SPILL, tank.variant.getFluid()), pos.getX() + net.minecraft.util.Mth.lerp(random.nextDouble(), box.minX, box.maxX),
                pos.getY() + box.maxY * fill * random.nextDouble(), pos.getZ() + net.minecraft.util.Mth.lerp(random.nextDouble(), box.minZ, box.maxZ), 1, 0, 0, 0, 1);
        tank.variant = FluidVariant.blank(); tank.amount = 0; writeFluid();
    }

    @Override public AbstractContainerMenu createMenu(int id, Inventory player, Player actor)
    {
        return canInteract() ? BarrelMenu.create(id, player, this) : null;
    }

    @Override protected void loadAdditional(ValueInput in)
    {
        super.loadAdditional(in);
        if (in.getBooleanOr("barrel_menu_view", false)) { loadMenuView(in); return; }
        inventory.clearContent();
        excess.clear(); unresolved.clear(); unresolvedExcess.clear();
        pendingItem = null;
        lastUpdateTick = in.getLongOr("lastUpdateTick", Integer.MIN_VALUE);
        sealedTick = in.getLongOr("sealedTick", 0);
        recipeTick = in.getLongOr("recipeTick", -1);
        final String recipe = in.getStringOr("barrel_active_recipe", "");
        activeRecipe = recipe.isBlank() ? null : Identifier.tryParse(recipe);
        if (activeRecipe != null && activeRecipe.getPath().isEmpty()) activeRecipe = null;
        archivedLegacy = in.read("legacy_barrel_archive", CompoundTag.CODEC).orElseGet(CompoundTag::new);
        archivedItem = in.read("legacy_barrel_item_archive", CompoundTag.CODEC).orElseGet(CompoundTag::new);
        final var ops = in.lookup().createSerializationContext(NbtOps.INSTANCE);
        final List<CompoundTag> entries = new ArrayList<>();
        in.read("Items", CompoundTag.CODEC.listOf()).ifPresent(entries::addAll);
        in.read("barrel_unresolved", CompoundTag.CODEC.listOf()).ifPresent(entries::addAll);
        final Optional<CompoundTag> old = in.read("inventory", CompoundTag.CODEC);
        if (old.isPresent())
        {
            archivedLegacy = old.get().copy();
            entries.addAll(old.get().getCompoundOrEmpty("inventory").getListOrEmpty("Items").compoundStream().toList());
        }
        for (CompoundTag raw : entries)
        {
            final var item = ItemStackWithSlot.CODEC.parse(ops, raw).result();
            if (item.isPresent() && item.get().isValidInContainer(3) && inventory.getItem(item.get().slot()).isEmpty())
                inventory.getItems().set(item.get().slot(), item.get().stack()); // Not setItem, which trims older, larger stacks
            else unresolved.add(raw.copy());
        }
        final List<CompoundTag> extra = new ArrayList<>();
        if (old.isPresent()) extra.addAll(old.get().getListOrEmpty("excess").compoundStream().toList());
        in.read("barrel_excess", CompoundTag.CODEC.listOf()).ifPresent(extra::addAll);
        for (CompoundTag raw : extra)
        {
            final var item = ItemStack.OPTIONAL_CODEC.parse(ops, raw).result();
            if (item.isPresent() && !item.get().isEmpty()) excess.add(item.get());
            else unresolvedExcess.add(raw.copy());
        }
        rawFluid = in.read("barrel_fluid", CompoundTag.CODEC).orElseGet(() -> old.map(tag -> tag.getCompoundOrEmpty("tank").getCompoundOrEmpty("Fluid").copy()).orElseGet(CompoundTag::new));
        readFluid(in.lookup());
        pendingItem = in.read("pending_barrel_component", CompoundTag.CODEC).orElse(null);
    }

    @Override protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, inventory.getItems());
        if (!unresolved.isEmpty()) out.store("barrel_unresolved", CompoundTag.CODEC.listOf(), unresolved);
        final List<CompoundTag> extra = new ArrayList<>(unresolvedExcess);
        if (!excess.isEmpty())
        {
            if (level == null) throw new IllegalStateException("Cannot save barrel inventory without registry access");
            final var ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            for (ItemStack item : excess)
                extra.add(ItemStack.OPTIONAL_CODEC.encodeStart(ops, item).getOrThrow().asCompound().orElseThrow());
        }
        if (!extra.isEmpty()) out.store("barrel_excess", CompoundTag.CODEC.listOf(), extra);
        if (!rawFluid.isEmpty()) out.store("barrel_fluid", CompoundTag.CODEC, rawFluid);
        if (!archivedLegacy.isEmpty()) out.store("legacy_barrel_archive", CompoundTag.CODEC, archivedLegacy);
        if (!archivedItem.isEmpty()) out.store("legacy_barrel_item_archive", CompoundTag.CODEC, archivedItem);
        if (pendingItem != null) out.store("pending_barrel_component", CompoundTag.CODEC, pendingItem);
        out.putLong("lastUpdateTick", lastUpdateTick); out.putLong("sealedTick", sealedTick); out.putLong("recipeTick", recipeTick);
        if (activeRecipe != null) out.putString("barrel_active_recipe", activeRecipe.toString());
    }

    @Override protected void applyImplicitComponents(DataComponentGetter components)
    {
        super.applyImplicitComponents(components);
        final CompoundTag old = components.get(Barrel.LEGACY);
        if (old != null && !old.isEmpty()) pendingItem = old.copy();
    }

    private void importItem(CompoundTag raw, ServerLevel server)
    {
        if (raw.getList("items").isEmpty() || raw.getCompound("fluid").isEmpty()) return;
        archivedItem = raw.copy();
        final var ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        final List<CompoundTag> items = raw.getListOrEmpty("items").compoundStream().toList();
        for (int i = 0; i < items.size(); i++)
        {
            final CompoundTag entry = items.get(i);
            final var parsed = ItemStack.OPTIONAL_CODEC.parse(ops, entry).result();
            if (parsed.isEmpty()) unresolvedExcess.add(entry.copy());
            else if (i == 0 && inventory.getItem(2).isEmpty()) inventory.setItem(2, parsed.get());
            else if (!parsed.get().isEmpty()) excess.add(parsed.get());
        }
        rawFluid = raw.getCompoundOrEmpty("fluid").copy();
        readFluid(server.registryAccess());
        sealedTick = raw.getLongOr("sealedTick", -1); recipeTick = raw.getLongOr("recipeTick", -1);
        pendingItem = null;
        setChanged();
    }

    private void readFluid(net.minecraft.core.HolderGetter.Provider registries)
    {
        tank.variant = FluidVariant.blank(); tank.amount = 0; invalidFluid = false;
        if (!rawFluid.contains("id") && !rawFluid.contains("amount") && !rawFluid.contains("components")) return;
        final Identifier id = Identifier.tryParse(rawFluid.getStringOr("id", ""));
        final int amount = rawFluid.getIntOr("amount", 0);
        final Fluid fluid = id == null ? Fluids.EMPTY : BuiltInRegistries.FLUID.getOptional(id).orElse(Fluids.EMPTY);
        if (fluid == Fluids.EMPTY || amount <= 0) { invalidFluid = true; return; }
        DataComponentPatch patch = DataComponentPatch.EMPTY;
        if (rawFluid.contains("components"))
        {
            patch = DataComponentPatch.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), rawFluid.get("components")).result().orElse(null);
            if (patch == null) { invalidFluid = true; return; }
        }
        final long droplets = rawFluid.getLongOr("fabric_droplets", (long) amount * PER_MB);
        if (droplets <= 0 || droplets / PER_MB + (droplets % PER_MB == 0 ? 0 : 1) != amount) { invalidFluid = true; return; }
        tank.variant = FluidVariant.of(fluid, patch); tank.amount = droplets;
    }

    boolean canEncode(FluidVariant variant)
    {
        return variant.getComponentsPatch().isEmpty() || (level != null && DataComponentPatch.CODEC.encodeStart(
            level.registryAccess().createSerializationContext(NbtOps.INSTANCE), variant.getComponentsPatch()).result().isPresent());
    }

    private void writeFluid()
    {
        final CompoundTag next = rawFluid.copy();
        if (tank.amount == 0)
        {
            next.remove("id"); next.remove("amount"); next.remove("components"); next.remove("fabric_droplets");
            rawFluid = next;
            return;
        }
        next.putString("id", BuiltInRegistries.FLUID.getKey(tank.variant.getFluid()).toString());
        next.putInt("amount", (int) Math.min(Integer.MAX_VALUE, tank.amount / PER_MB + (tank.amount % PER_MB == 0 ? 0 : 1)));
        next.putLong("fabric_droplets", tank.amount);
        next.remove("components");
        if (!tank.variant.getComponentsPatch().isEmpty())
        {
            if (level == null) throw new IllegalStateException("Cannot save barrel fluid without registry access");
            next.put("components", DataComponentPatch.CODEC.encodeStart(
                level.registryAccess().createSerializationContext(NbtOps.INSTANCE), tank.variant.getComponentsPatch()).getOrThrow());
        }
        rawFluid = next;
    }
}

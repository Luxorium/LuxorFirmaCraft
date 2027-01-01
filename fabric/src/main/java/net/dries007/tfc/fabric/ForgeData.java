/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.dries007.tfc.fabric.util.data.Fuel;

final class ForgeData extends BlockEntity implements WorldlyContainer, BellowsConsumer
{
    static final int SIZE = 14, INPUT = 5, EXTRA = 10;
    private static final TagKey<Item> FUEL = TagKey.create(Registries.ITEM, LFC.id("forge_fuel"));
    private final NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    private List<CompoundTag> unresolved = List.of();
    final SimpleContainerData meters = new SimpleContainerData(1);
    private float temperature, burnTemperature;
    private int burnTicks, airTicks;
    private long lastPlayerTick = -1;
    ForgeData(BlockPos pos, BlockState state) { super(Forge.TYPE, pos, state); }
    /** What players see inside. They are told when it changes. */
    private Object shown;
    private void show(ServerLevel level)
    {
        final Object now = List.of(items.subList(INPUT, SIZE).stream().map(ItemStack::getItem).toList(), java.util.Arrays.stream(glows(level)).boxed().toList());
        if (now.equals(shown)) return;
        shown = now;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() { return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries)
    {
        final CompoundTag tag = saveCustomOnly(registries);
        if (level instanceof ServerLevel server) tag.putIntArray("glow", glows(server));
        return tag;
    }
    /** How brightly each item glows from its heat, from 0 to 15. */
    private int[] glow = new int[SIZE - INPUT];
    int glow(int index) { return index < glow.length ? glow[index] : 0; }
    private int[] glows(ServerLevel level)
    {
        final long now = CalendarSystem.playerTicks(level);
        final int[] result = new int[SIZE - INPUT];
        for (int i = 0; i < result.length; i++)
        {
            final ItemStack stack = items.get(INPUT + i);
            final HeatComponent heat = stack.get(HeatComponent.TYPE);
            if (heat != null) result[i] = HeatGlow.level(heat.temperature(stack, now));
        }
        return result;
    }
    float inspectionTemperature() { return temperature; }
    private boolean reserved(int slot) { return FirepitInventory.reserved(unresolved, slot); }
    @Override public void intakeAir(int amount) { airTicks = Math.clamp(airTicks + amount, 0, 600); setChanged(); }
    void initialize(ServerLevel level) { burnTicks = 200; burnTemperature = 500; lastPlayerTick = CalendarSystem.playerTicks(level); setChanged(); }
    boolean light(ServerLevel level)
    {
        if (getBlockState().getValue(Forge.HEAT) > 0) return true;
        if (!consumeFuel()) return false;
        lastPlayerTick = CalendarSystem.playerTicks(level);
        level.setBlock(worldPosition, getBlockState().setValue(Forge.HEAT, 2), Block.UPDATE_ALL);
        setChanged(); return true;
    }
    boolean extinguish(ServerLevel level)
    {
        if (temperature <= 0) return false;
        level.setBlockAndUpdate(worldPosition, getBlockState().setValue(Forge.HEAT, 0));
        burnTicks = 0; burnTemperature = 0; setChanged(); return true;
    }
    private boolean consumeFuel()
    {
        for (int i = 0; i < INPUT; i++)
        {
            if (reserved(i)) continue;
            final ItemStack stack = items.get(i);
            if (stack.isEmpty()) continue;
            final Fuel fuel = Fuel.get(stack);
            if (fuel == null || fuel.duration() <= 0 || !stack.is(FUEL)) continue;
            removeItem(i, 1);
            burnTicks += fuel.duration(); burnTemperature = fuel.temperature();
            return true;
        }
        return false;
    }
    /** Moves fuel into the lowest free slots, which are the next to burn. */
    private void cascadeFuel()
    {
        int free = 0;
        for (int i = 0; i < INPUT; i++)
        {
            if (reserved(i) || items.get(i).isEmpty()) continue;
            while (free < i && (reserved(free) || !items.get(free).isEmpty())) free++;
            if (free < i) { items.set(free, items.get(i)); items.set(i, ItemStack.EMPTY); }
        }
    }
    boolean insertHand(ItemStack stack, Player player)
    {
        int first, last;
        if (stack.is(FUEL) && Fuel.get(stack) != null) { first = 0; last = INPUT; }
        else if (stack.getItem() instanceof MoldItem && !stack.has(Casting.METAL)) { first = EXTRA; last = SIZE; }
        else if (!stack.isDamageableItem() && level instanceof ServerLevel server && server.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE, new FirepitHeatingRecipe.Input(stack), server).isPresent()) { first = INPUT; last = EXTRA; }
        else return false;
        boolean inserted = false;
        for (int slot = first; slot < last && !stack.isEmpty(); slot++)
            if (!reserved(slot) && items.get(slot).isEmpty())
            {
                setItem(slot, stack.consumeAndReturn(1, player)); inserted = true;
                if (first != 0) break;
            }
        return inserted;
    }
    static void tick(Level world, BlockPos pos, BlockState state, ForgeData forge)
    {
        if (!(world instanceof ServerLevel level)) return;
        final long now = CalendarSystem.playerTicks(level);
        if (level.getGameTime() % 4 == 0) forge.show(level);
        if (level.getGameTime() % 20 == 0)
            for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class,
                new AABB(pos.getX() - .2, pos.getY() + .875, pos.getZ() - .2, pos.getX() + 1.2, pos.getY() + 1.25, pos.getZ() + 1.2), ItemEntity::isAlive))
            {
                final ItemStack found = entity.getItem();
                if (!found.is(FUEL) || Fuel.get(found) == null) continue;
                for (int i = 0; i < INPUT && !found.isEmpty(); i++)
                    if (!forge.reserved(i) && forge.items.get(i).isEmpty()) forge.setItem(i, found.split(1));
                if (found.isEmpty()) entity.discard(); else entity.setItem(found);
            }
        boolean lit = state.getValue(Forge.HEAT) > 0;
        if (!lit) { forge.burnTicks = 0; forge.burnTemperature = 0; }
        final boolean rain = level.isRainingAt(pos.above()) || level.isRainingAt(pos.above(2));
        if (lit && rain && level.getRandom().nextFloat() < 0.15f)
            net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.getOptional(LFC.id("item.cool")).ifPresent(sound ->
                level.playSound(null, pos, sound, net.minecraft.sounds.SoundSource.BLOCKS, 1 + level.getRandom().nextFloat(), level.getRandom().nextFloat() + 1));
        final long elapsed = forge.lastPlayerTick < 0 ? 1 : Math.max(0, now - forge.lastPlayerTick);
        long missed = Math.max(0, elapsed - 1);
        while (lit && missed > 0)
        {
            int spent = (int) Math.min(missed, Math.max(0, forge.burnTicks));
            forge.burnTicks -= spent; missed -= spent;
            if (forge.burnTicks <= 0 && !forge.consumeFuel() && missed > 0)
            {
                lit = false; forge.burnTicks = 0; forge.burnTemperature = 0;
                for (int i = INPUT; i < EXTRA; i++) HeatComponent.setTemperature(forge.items.get(i), level, 0);
            }
        }
        if (lit && elapsed > 0)
        {
            if (forge.burnTicks > 0) forge.burnTicks -= rain || forge.airTicks > 0 ? 2 : 1;
            if (forge.burnTicks <= 0 && !forge.consumeFuel()) { lit = false; forge.burnTicks = 0; forge.burnTemperature = 0; }
        }
        if (forge.airTicks > 0) forge.airTicks--;
        forge.temperature = HeatCapability.adjustDeviceTemp(forge.temperature, forge.burnTemperature, forge.airTicks, rain);
        DeviceHeat.provide(level, pos.above(), forge.temperature);
        if (forge.temperature > 0) for (int i = INPUT; i < EXTRA; i++) forge.heat(level, i);
        forge.cascadeFuel();
        forge.meters.set(0, (int) forge.temperature);
        forge.lastPlayerTick = now;
        final int visual = lit ? Math.clamp((int) (forge.temperature / 1600f * 6) + 1, 1, 7) : 0;
        if (state.getValue(Forge.HEAT) != visual) level.setBlock(pos, state.setValue(Forge.HEAT, visual), Block.UPDATE_CLIENTS);
        forge.setChanged();
    }
    private void heat(ServerLevel level, int slot)
    {
        if (reserved(slot)) return;
        final ItemStack stack = items.get(slot); if (stack.isEmpty()) return;
        if (Casting.canFire(stack))
        {
            final ItemStack heated = Casting.heatInDevice(level, stack, temperature, 3);
            if (heated != stack) setItem(slot, heated);
            return;
        }
        final HeatComponent old = stack.get(HeatComponent.TYPE);
        final Metals.Heat definition = Metals.heat(stack);
        if (old == null && definition == null) return;
        final long now = CalendarSystem.playerTicks(level);
        final float capacity = old != null ? old.capacity(stack) : definition == null ? 1.2f : definition.capacity();
        final float previous = old == null ? 0 : old.temperature(stack, now);
        final float current = HeatCapability.addTemp(previous, capacity, temperature, 3);
        stack.set(HeatComponent.TYPE, new HeatComponent(old == null ? definition == null ? 1.2f : 0f : old.heatCapacity(), current, now));
        final FirepitHeatingRecipe.Input input = new FirepitHeatingRecipe.Input(stack);
        final var recipe = level.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE, input, level).map(h -> h.value()).orElse(null);
        if (recipe == null || current < recipe.temperature()) return;
        processHeating(level, slot, recipe, current);
    }

    /** Plan on detached receiver stacks; discard fluid that does not fit. */
    boolean processHeating(ServerLevel level, int slot, FirepitHeatingRecipe recipe, float current)
    {
        if (slot < INPUT || slot >= EXTRA || reserved(slot)) return false;
        final ItemStack stack = items.get(slot);
        if (stack.isEmpty()) return false;
        final var output = recipe.output();
        ItemStack item = recipe.assemble(new FirepitHeatingRecipe.Input(stack));
        if (!output.item().isEmpty() && item.isEmpty()) return false;
        final ItemStack[] receivers = new ItemStack[SIZE - EXTRA];
        final boolean[] blocked = new boolean[receivers.length];
        for (int i = 0; i < receivers.length; i++)
        {
            receivers[i] = items.get(EXTRA + i).copy();
            blocked[i] = reserved(EXTRA + i);
        }
        final int amount = recipe.useDurability() && stack.isDamageableItem() && stack.getMaxDamage() > 0
            ? (int) (output.amount() * (1f - (float) stack.getDamageValue() / stack.getMaxDamage())) : output.amount();
        boolean unresolvedReceiver = false;
        for (boolean reserved : blocked) unresolvedReceiver |= reserved;
        if (!output.fluid().isEmpty() && !(unresolvedReceiver
            ? FirepitFluidOutput.fill(receivers, blocked, output.fluid(), amount, current, level)
            : FirepitFluidOutput.fillPartial(receivers, blocked, output.fluid(), amount, current, level))) return false;
        if (!item.isEmpty() && output.chance() < 1 && level.getRandom().nextFloat() >= output.chance()) item = ItemStack.EMPTY;
        if (!item.isEmpty())
        {
            if (output.copyFood()) item = Survival.copyAge(level, stack, item);
            Survival.applyTrait(level, item, LFC.id("charcoal_grilled"));
            HeatComponent.setTemperature(item, level, current);
        }
        for (int i = 0; i < receivers.length; i++) if (!blocked[i]) setItem(EXTRA + i, receivers[i]);
        setItem(slot, item);
        return true;
    }
    @Override protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out); ContainerHelper.saveAllItems(out, items); FirepitInventory.save(out, unresolved);
        out.putFloat("temperature", temperature); out.putFloat("burnTemperature", burnTemperature);
        out.putInt("burnTicks", burnTicks); out.putInt("airTicks", airTicks); out.putLong("lastPlayerTick", lastPlayerTick);
    }
    @Override protected void loadAdditional(ValueInput in)
    {
        super.loadAdditional(in); items.clear(); unresolved = FirepitInventory.load(in, items);
        temperature = in.getFloatOr("temperature", 0); burnTemperature = in.getFloatOr("burnTemperature", 0);
        burnTicks = Math.max(0, in.getIntOr("burnTicks", 0)); airTicks = Math.clamp(in.getIntOr("airTicks", 0), 0, 600);
        lastPlayerTick = in.getLongOr("lastPlayerTick", -1);
        glow = in.getIntArray("glow").orElseGet(() -> new int[SIZE - INPUT]);
    }
    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state)
    {
        super.preRemoveSideEffects(pos, state);
        if (!(level instanceof ServerLevel)) return;
        for (ItemStack stack : items) if (!stack.isEmpty()) Block.popResource(level, pos, stack.copyAndClear());
        if (!unresolved.isEmpty())
        {
            final ItemStack recovery = new ItemStack(LFC.item("charcoal_forge_recovery"));
            recovery.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(Forge.TYPE, FirepitInventory.salvage(unresolved)));
            Block.popResource(level, pos, recovery); unresolved = List.of();
        }
    }
    @Override public int getContainerSize() { return SIZE; }
    @Override public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
    @Override public ItemStack getItem(int slot) { return items.get(slot); }
    @Override public ItemStack removeItem(int slot, int amount) { final ItemStack result = ContainerHelper.removeItem(items, slot, amount); if (!result.isEmpty()) setChanged(); return result; }
    @Override public ItemStack removeItemNoUpdate(int slot) { return ContainerHelper.takeItem(items, slot); }
    @Override public void setItem(int slot, ItemStack stack) { items.set(slot, stack); setChanged(); }
    @Override public void clearContent() { items.clear(); setChanged(); }
    @Override public boolean stillValid(Player player) { return Container.stillValidBlockEntity(this, player); }
    @Override public int getMaxStackSize() { return 1; }
    @Override public boolean canPlaceItem(int slot, ItemStack stack)
    {
        if (reserved(slot)) return false;
        if (slot < INPUT) return stack.is(FUEL) && Fuel.get(stack) != null;
        if (slot < EXTRA) return Metals.heat(stack) != null || stack.has(HeatComponent.TYPE) || Casting.canFire(stack);
        if (stack.isEmpty() || (Metals.heat(stack) == null && !stack.has(HeatComponent.TYPE) && !Casting.canFire(stack))) return false;
        final var context = net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext.withConstant(stack.copyWithCount(1));
        return context.find(net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.ITEM) != null;
    }
    @Override public int[] getSlotsForFace(Direction side) { return !TFCConfig.SERVER.charcoalForgeEnableAutomation.get() ? new int[0] : side == Direction.UP ? new int[] {0,1,2,3,4} : new int[] {5,6,7,8,9}; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) { return TFCConfig.SERVER.charcoalForgeEnableAutomation.get() && side != Direction.DOWN && canPlaceItem(slot, stack); }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) { return TFCConfig.SERVER.charcoalForgeEnableAutomation.get() && side == Direction.DOWN && slot >= INPUT && slot < EXTRA && !reserved(slot); }
}

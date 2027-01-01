/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.dries007.tfc.fabric.common.component.food.FoodData;

/** One-bucket cooking pot with five ingredient slots and persistent jam/soup output. */
final class FirepitPotData extends FirepitData implements PotOutput.Access
{
    private static final long PER_MB = FluidConstants.BUCKET / 1000;
    private static final TagKey<Fluid> ALLOWED = TagKey.create(Registries.FLUID, LFC.id("usable_in_pot"));
    private CompoundTag rawFluid = new CompoundTag();
    private net.minecraft.nbt.Tag unresolvedOutput;
    private boolean invalidFluid;
    private int preBoilingTicks, boilingTicks, lastHash;
    private FirepitPotRecipes.Recipe recipe;
    private long recipeEpoch = -1;
    private boolean recipeScanned;
    private PotOutput output = PotOutput.EMPTY;
    private boolean needsClientSync = true;
    private int visualKind, visualServings, visualColor = -1;
    private float visualHeight = .625f;
    private ItemStack visualOutput = ItemStack.EMPTY;
    private FluidVariant visualFluid = FluidVariant.blank();
    private String visualTexture = "";
    private boolean visualBoiling;
    @Override public void setChanged() { super.setChanged(); needsClientSync = true; }
    void flushClientSync(ServerLevel level)
    {
        if (needsClientSync && level.getGameTime() % 5 == 0)
        {
            needsClientSync = false;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }
    ItemStack inspectionOutput() { return unresolvedOutput != null ? ItemStack.EMPTY : output.displayItem(); }
    boolean isBoiling() { return boilingTicks > 0; }
    int boilingPhase() { return boilingTicks > 0 ? Math.floorMod(boilingTicks, 35) + 1 : 0; }
    ItemStack visualOutput() { return visualOutput; }
    int visualColor() { return visualColor; }
    float visualHeight() { return visualHeight; }
    int visualKind() { return visualKind; }
    int visualServings() { return visualServings; }
    FluidVariant visualFluid() { return visualFluid; }
    String visualTexture() { return visualTexture; }
    boolean visualBoiling() { return visualBoiling; }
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
        tag.put("pot_items", items);
        boolean visible = !output.isEmpty();
        int kind = visible && output.texture() != null ? 3 : visible && output.fluidColor() != -1 ? 2
            : tank.amount > 0 && !tank.variant.isBlank() ? 1 : 0;
        tag.putInt("pot_visual_kind", kind);
        ItemStack display = visible ? output.displayItem() : ItemStack.EMPTY;
        tag.putInt("pot_visual_servings", display.getCount());
        tag.putInt("pot_visual_color", visible ? output.fluidColor() : -1);
        tag.putFloat("pot_visual_height", visible ? output.fluidYLevel() : .625f);
        if (kind == 1) FluidVariant.CODEC.encodeStart(ops, tank.variant).result().ifPresent(value -> tag.put("pot_visual_fluid", value));
        if (kind == 3) tag.putString("pot_visual_texture", output.texture().toString());
        if (!display.isEmpty()) ItemStack.CODEC.encodeStart(ops, display).result().ifPresent(value -> tag.put("pot_visual_output", value));
        tag.putBoolean("pot_visual_boiling", boilingTicks > 0);
        return tag;
    }
    private void loadClientView(ValueInput input)
    {
        var raw = input.read("pot_items", PotteryLegacyComponents.RAW_TAG);
        var decoded = raw.flatMap(tag -> ItemStackWithSlot.CODEC.listOf().parse(input.lookup().createSerializationContext(NbtOps.INSTANCE), tag).result());
        if (decoded.isPresent() && decoded.get().stream().allMatch(entry -> entry.slot() >= INPUT && entry.slot() < 9)
            && decoded.get().stream().map(ItemStackWithSlot::slot).distinct().count() == decoded.get().size())
        {
            for (int slot = INPUT; slot < 9; slot++) inventory.setItem(slot, ItemStack.EMPTY);
            for (ItemStackWithSlot entry : decoded.get()) inventory.setItem(entry.slot(), entry.stack());
        }
        visualKind = Math.clamp(input.getIntOr("pot_visual_kind", 0), 0, 3);
        visualServings = Math.clamp(input.getIntOr("pot_visual_servings", 0), 0, 64);
        visualFluid = input.read("pot_visual_fluid", PotteryLegacyComponents.RAW_TAG).flatMap(tag ->
            FluidVariant.CODEC.parse(input.lookup().createSerializationContext(NbtOps.INSTANCE), tag).result()).orElse(FluidVariant.blank());
        visualTexture = input.getStringOr("pot_visual_texture", "");
        visualColor = input.getIntOr("pot_visual_color", -1);
        float height = input.getFloatOr("pot_visual_height", .625f);
        visualHeight = Float.isFinite(height) ? Math.clamp(height, 0f, 1f) : .625f;
        visualOutput = input.read("pot_visual_output", PotteryLegacyComponents.RAW_TAG).flatMap(tag ->
            ItemStack.CODEC.parse(input.lookup().createSerializationContext(NbtOps.INSTANCE), tag).result()).orElse(ItemStack.EMPTY);
        visualBoiling = input.getBooleanOr("pot_visual_boiling", false);
    }
    final SingleFluidStorage tank = new SingleFluidStorage() {
        @Override protected long getCapacity(FluidVariant variant) { return Math.max(FluidConstants.BUCKET, amount); }
        @Override protected boolean canInsert(FluidVariant variant) { return canInteract() && !locked() && variant.getFluid().builtInRegistryHolder().is(ALLOWED) && canEncode(variant); }
        @Override protected boolean canExtract(FluidVariant variant) { return canInteract() && !locked() && canEncode(variant); }
        @Override protected void onFinalCommit() { writeFluid(); recipe = null; recipeScanned = false; setChanged(); }
    };
    FirepitPotData(BlockPos pos, BlockState state) { super(FirepitPot.type, pos, state, 9); }
    boolean hasOutput() { return unresolvedOutput != null || !output.isEmpty(); }
    boolean canInteract()
    {
        if (invalidFluid || unresolvedOutput != null) return false;
        for (int slot = INPUT; slot < 9; slot++) if (reserved(slot)) return false;
        return true;
    }
    boolean locked() { return hasOutput() || preBoilingTicks >= 100 && (recipe == null || grillTemperature() > recipe.temperature()); }
    /** Hot enough for the recipe inside. Until it cools down, the pot can not be picked up or emptied by hand. */
    boolean cooking()
    {
        if (hasOutput()) return false;
        final FirepitPotRecipes.Recipe r = level instanceof ServerLevel server ? current(server) : recipe;
        return r != null && grillTemperature() > r.temperature();
    }
    /** Anything left in the pot is lost when it is picked up. */
    boolean canRemovePot() { return canInteract() && !cooking(); }
    SingleSlotStorage<FluidVariant> fluidStorage(Direction side)
    {
        if (side != null && !TFCConfig.SERVER.firePitEnableAutomation.get()) return null;
        final boolean insert = side == null || side == Direction.UP;
        final boolean extract = side == null || side.getAxis().isHorizontal();
        if (!insert && !extract) return null;
        return new SingleSlotStorage<>() {
            @Override public long insert(FluidVariant resource, long amount, TransactionContext tx) { return insert ? tank.insert(resource, amount, tx) : 0; }
            @Override public long extract(FluidVariant resource, long amount, TransactionContext tx) { return extract ? tank.extract(resource, amount, tx) : 0; }
            @Override public boolean isResourceBlank() { return tank.isResourceBlank(); }
            @Override public FluidVariant getResource() { return tank.getResource(); }
            @Override public long getAmount() { return tank.getAmount(); }
            @Override public long getCapacity() { return Math.max(FluidConstants.BUCKET, tank.getAmount()); }
        };
    }
    private List<ItemStack> inputs()
    {
        List<ItemStack> result = new ArrayList<>(5);
        for (int slot = INPUT; slot < 9; slot++) result.add(inventory.getItem(slot));
        return result;
    }
    private FirepitPotRecipes.Recipe current(ServerLevel level)
    {
        List<ItemStack> inputs = inputs();
        if (recipeEpoch != FirepitPotRecipes.epoch()) { recipe = null; recipeScanned = false; recipeEpoch = FirepitPotRecipes.epoch(); }
        int hash = 31 * ItemStack.hashStackList(inputs) + tank.variant.hashCode() + Long.hashCode(tank.amount);
        if (!recipeScanned || hash != lastHash || recipe != null && !recipe.matches(inputs, tank.variant, tank.amount, level))
        { lastHash = hash; recipe = FirepitPotRecipes.find(inputs, tank.variant, tank.amount, level); recipeScanned = true; }
        return recipe;
    }
    @Override protected void cook(ServerLevel level)
    {
        if (!canInteract() || hasOutput()) return;
        FirepitPotRecipes.Recipe r = current(level);
        if (r == null || grillTemperature() <= r.temperature())
        { if (preBoilingTicks != 0 || boilingTicks != 0) { preBoilingTicks = boilingTicks = 0; setChanged(); } return; }
        if (preBoilingTicks < 100) { preBoilingTicks++; return; }
        if (boilingTicks < r.duration()) { boilingTicks++; return; }
        finish(level, r);
    }
    @Override protected void coolInstantly(ServerLevel level) { preBoilingTicks = boilingTicks = 0; setChanged(); }
    @Override protected void catchUp(ServerLevel level, long ticks, boolean exhausted)
    {
        // A pot which had not begun boiling when unloaded cannot acquire
        // pre-boiling progress during the calendar skip.
        if (ticks <= 0 || boilingTicks <= 0 || !canInteract() || hasOutput()) return;
        FirepitPotRecipes.Recipe r = current(level);
        if (r == null) return;
        if (exhausted)
        {
            // Only an exhausted burn completes a recipe during catch-up;
            // ordinary ongoing burns finish on the next loaded tick instead.
            if (ticks > (long) r.duration() - boilingTicks
                && preBoilingTicks >= 100 && grillTemperature() > r.temperature()) finish(level, r);
        }
        else boilingTicks = ticks >= Integer.MAX_VALUE - (long) boilingTicks ? Integer.MAX_VALUE : (int) (boilingTicks + ticks);
    }
    private void finish(ServerLevel level, FirepitPotRecipes.Recipe r)
    {
        List<ItemStack> occupied = inputs().stream().filter(s -> !s.isEmpty()).map(ItemStack::copy).toList();
        PotOutput result;
        if (r.type().equals("tfc:pot"))
        {
            List<ItemStack> items = new ArrayList<>();
            for (int i = 0; i < r.outputs().size(); i++)
            {
                ItemStack source = i < occupied.size() ? occupied.get(i) : ItemStack.EMPTY;
                ItemStack item = r.outputs().get(i).applySingle(source, level, occupied);
                if (item.isEmpty()) return;
                items.add(item);
            }
            FluidVariant fluid = FluidVariant.blank();
            if (!r.outputFluid().isEmpty())
            {
                Identifier id = Identifier.tryParse(r.outputFluid());
                Fluid found = id == null ? Fluids.EMPTY : BuiltInRegistries.FLUID.getOptional(id).orElse(Fluids.EMPTY);
                if (found == Fluids.EMPTY || r.outputMb() <= 0 || r.outputMb() > 1000) return;
                fluid = FluidVariant.of(found);
            }
            result = new PotOutputs.Simple(items, fluid, r.outputMb() * PER_MB,
                !r.usesAllFluid() && fluid.isBlank(), r.fluidMb() * PER_MB);
        }
        else if (r.type().equals("tfc:pot_jam"))
        {
            ItemStack unsealed = stack(r.unsealed(), r.servings()), sealed = stack(r.sealed(), r.servings());
            Identifier texture = Identifier.tryParse(r.texture());
            if (unsealed.isEmpty() || sealed.isEmpty() || texture == null) return;
            result = new PotOutputs.Jam(unsealed, sealed, texture);
        }
        else
        {
            ItemStack soup = makeSoup(level, occupied);
            if (soup.isEmpty()) return;
            result = new PotOutputs.Soup(soup);
        }
        for (int slot = INPUT; slot < 9; slot++)
        {
            ItemStack original = inventory.getItem(slot);
            var remainder = original.isEmpty() ? null : original.getItem().getCraftingRemainder();
            inventory.setItem(slot, remainder == null ? ItemStack.EMPTY : remainder.create());
        }
        result.onFinish(this);
        output = result.isEmpty() ? PotOutput.EMPTY : result;
        writeFluid(); preBoilingTicks = boilingTicks = 0; recipe = null; recipeScanned = false; setChanged();
    }
    @Override public void setResultItem(int index, ItemStack stack)
    {
        if (index < 0 || index >= 5) throw new IndexOutOfBoundsException(index);
        inventory.setItem(INPUT + index, stack);
    }
    @Override public void setResultFluid(FluidVariant fluid, long amount, boolean retainRemainder, long consumed)
    {
        java.util.Objects.requireNonNull(fluid, "fluid");
        if (amount < 0 || amount > FluidConstants.BUCKET || consumed < 0 || fluid.isBlank() != (amount == 0))
            throw new IllegalArgumentException("Invalid pot output fluid");
        if (retainRemainder && fluid.isBlank())
        {
            tank.amount = Math.max(0, tank.amount - consumed);
            if (tank.amount == 0) tank.variant = FluidVariant.blank();
        }
        else
        {
            tank.variant = fluid; tank.amount = fluid.isBlank() ? 0 : amount;
        }
    }
    private static ItemStack stack(String name, int count)
    {
        Identifier id = Identifier.tryParse(name);
        return id == null || count <= 0 ? ItemStack.EMPTY : BuiltInRegistries.ITEM.getOptional(id).map(item -> new ItemStack(item, count)).orElse(ItemStack.EMPTY);
    }
    static ItemStack makeSoup(ServerLevel level, List<ItemStack> inputs)
    {
        float water = 20f, saturation = 2f; float[] nutrients = new float[5]; int count = 0;
        for (ItemStack item : inputs)
        {
            SurvivalFood.Profile profile = SurvivalFood.profile(item);
            if (profile == null || Survival.isRotten(level, item)) return ItemStack.EMPTY;
            FoodData food = profile.food(); water += food.water() * 1.2f / (inputs.size() / 2 + 1);
            saturation += food.saturation() * 1.2f / (inputs.size() / 2 + 1);
            for (int i = 0; i < 5; i++) nutrients[i] += food.nutrients()[i] * 1.2f / (inputs.size() / 2 + 1);
            count++;
        }
        if (count == 0) return ItemStack.EMPTY;
        int most = 0; for (int i = 1; i < 5; i++) if (nutrients[i] > nutrients[most]) most = i;
        String[] names = {"grain", "fruit", "vegetables", "protein", "dairy"};
        ItemStack output = stack("tfc:food/" + names[most] + "_soup", count / 2 + 1);
        if (output.isEmpty()) return output;
        RecipeMeal.setIngredients(output, inputs);
        output.set(SurvivalFood.TYPE, new SurvivalFood(SurvivalFood.rounded(CalendarSystem.playerTicks(level)), -1, List.of(),
            Optional.of(new FoodData(4, water, saturation, 0, nutrients, 3.5f))));
        return output;
    }
    boolean serve(Player player, ItemStack held)
    {
        if (!canInteract() || held.isEmpty() || output.isEmpty()) return false;
        ItemStack result = output.take(held);
        if (result.isEmpty()) return false;
        held.shrink(1);
        if (!player.getInventory().add(result)) player.drop(result, false, net.minecraft.util.Prediction.SERVER_ONLY);
        if (output.isEmpty()) output = PotOutput.EMPTY;
        setChanged(); return true;
    }
    private boolean canEncode(FluidVariant variant)
    {
        return variant.getComponentsPatch().isEmpty() || level != null && DataComponentPatch.CODEC.encodeStart(
            level.registryAccess().createSerializationContext(NbtOps.INSTANCE), variant.getComponentsPatch()).result().isPresent();
    }
    private void writeFluid()
    {
        CompoundTag next = rawFluid.copy();
        if (tank.amount <= 0) { next.remove("id"); next.remove("amount"); next.remove("components"); next.remove("fabric_droplets"); rawFluid = next; return; }
        next.putString("id", BuiltInRegistries.FLUID.getKey(tank.variant.getFluid()).toString());
        next.putInt("amount", (int) ((tank.amount + PER_MB - 1) / PER_MB)); next.putLong("fabric_droplets", tank.amount);
        next.remove("components");
        if (!tank.variant.getComponentsPatch().isEmpty())
            next.put("components", DataComponentPatch.CODEC.encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), tank.variant.getComponentsPatch()).getOrThrow());
        rawFluid = next;
    }
    @Override protected void loadAdditional(ValueInput in)
    {
        super.loadAdditional(in);
        if (in.getBooleanOr("firepit_client_sync", false)) { loadClientView(in); return; }
        rawFluid = in.read("pot_fluid", CompoundTag.CODEC).orElseGet(() -> in.read("inventory", CompoundTag.CODEC)
            .map(old -> old.getCompoundOrEmpty("tank").getCompoundOrEmpty("Fluid").copy()).orElseGet(CompoundTag::new));
        tank.variant = FluidVariant.blank(); tank.amount = 0; invalidFluid = false;
        if (rawFluid.contains("id") || rawFluid.contains("amount") || rawFluid.contains("components"))
        {
            Identifier id = Identifier.tryParse(rawFluid.getStringOr("id", ""));
            Fluid fluid = id == null ? Fluids.EMPTY : BuiltInRegistries.FLUID.getOptional(id).orElse(Fluids.EMPTY);
            int mb = rawFluid.getIntOr("amount", 0);
            DataComponentPatch patch = rawFluid.contains("components") ? DataComponentPatch.CODEC.parse(in.lookup().createSerializationContext(NbtOps.INSTANCE), rawFluid.get("components")).result().orElse(null) : DataComponentPatch.EMPTY;
            long droplets = rawFluid.getLongOr("fabric_droplets", mb * PER_MB);
            if (fluid == Fluids.EMPTY || mb <= 0 || droplets <= 0 || patch == null) invalidFluid = true;
            else { tank.variant = FluidVariant.of(fluid, patch); tank.amount = droplets; }
        }
        preBoilingTicks = Math.max(0, in.getIntOr("preBoilingTicks", 0)); boilingTicks = Math.max(0, in.getIntOr("boilingTicks", 0));
        output = PotOutput.EMPTY;
        unresolvedOutput = in.read("output", PotteryLegacyComponents.RAW_TAG).orElse(null);
        if (unresolvedOutput instanceof CompoundTag)
        {
            var decoded = in.child("output").flatMap(PotOutput::read);
            if (decoded.isPresent()) { output = decoded.get(); unresolvedOutput = null; }
        }
        recipe = null; recipeScanned = false;
    }
    private CompoundTag outputTag(net.minecraft.core.HolderGetter.Provider registries)
    {
        if (output.isEmpty()) return new CompoundTag();
        var view = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, registries);
        PotOutput.write(view, output);
        return view.buildResult();
    }
    @Override protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out); if (!rawFluid.isEmpty()) out.store("pot_fluid", CompoundTag.CODEC, rawFluid);
        if (unresolvedOutput != null) out.store("output", PotteryLegacyComponents.RAW_TAG, unresolvedOutput);
        else if (!output.isEmpty()) PotOutput.write(out.child("output"), output);
        out.putInt("preBoilingTicks", preBoilingTicks); out.putInt("boilingTicks", boilingTicks);
    }
    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state)
    {
        super.preRemoveSideEffects(pos, state);
        // The contents spill when the pot breaks, but data which could not be read is kept.
        if (!(level instanceof ServerLevel server) || !invalidFluid && unresolvedOutput == null) return;
        CompoundTag data = new CompoundTag(); if (!rawFluid.isEmpty()) data.put("pot_fluid", rawFluid.copy());
        if (unresolvedOutput != null) data.put("output", unresolvedOutput.copy());
        else if (!output.isEmpty()) data.put("output", outputTag(server.registryAccess()));
        ItemStack recovery = new ItemStack(LFC.item(state.getBlock() instanceof FirepitStovePot ? "stove_pot" : "pot"));
        recovery.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(FirepitPot.type, data)); Block.popResource(server, pos, recovery);
    }
}

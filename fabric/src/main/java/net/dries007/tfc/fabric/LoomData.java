/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

class LoomData extends BlockEntity
{
    private final NonNullList<ItemStack> slots = NonNullList.withSize(2, ItemStack.EMPTY);
    private CompoundTag unresolved;
    private String lastTexture;
    private int progress;
    private long lastPushed;
    private boolean pending;
    private int visualMaxPieces, visualSteps;
    private String visualRecipeTexture;
    LoomData(BlockPos pos, BlockState state) { super(Loom.type, pos, state); }
    LoomData(net.minecraft.world.level.block.entity.BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
    protected boolean canPushManually() { return true; }
    boolean unresolved() { return unresolved != null; }
    ItemStack displayed() { return slots.get(1).isEmpty() ? slots.get(0) : slots.get(1); }
    int visualCount() { return slots.get(0).getCount(); }
    int visualProgress() { return progress; }
    int visualMaxPieces() { return visualMaxPieces; }
    int visualSteps() { return visualSteps; }
    String visualTexture() { return visualRecipeTexture != null ? visualRecipeTexture : lastTexture; }
    private void sync()
    {
        setChanged();
        if (level instanceof ServerLevel server) server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) { return saveCustomOnly(registries); }

    InteractionResult use(ServerLevel level, Player player, InteractionHand hand)
    {
        if (unresolved != null) { player.sendOverlayMessage(Component.literal("This loom contains unsupported saved data")); return InteractionResult.FAIL; }
        ItemStack input = slots.get(0), held = player.getItemInHand(hand);
        if (player.isShiftKeyDown())
        {
            if (input.isEmpty()) return InteractionResult.PASS;
            player.getInventory().placeItemBackInInventory(ContainerHelper.takeItem(slots, 0), Prediction.SERVER_ONLY);
            progress = 0; pending = false; lastTexture = null; sync(); return InteractionResult.SUCCESS;
        }
        if (!slots.get(1).isEmpty())
        {
            player.getInventory().placeItemBackInInventory(ContainerHelper.takeItem(slots, 1), Prediction.SERVER_ONLY);
            progress = 0; lastTexture = null; sync(); return InteractionResult.SUCCESS;
        }
        if (input.isEmpty() && !held.isEmpty())
        {
            LoomRecipes.Recipe recipe = LoomRecipes.find(held, level);
            if (recipe == null) return InteractionResult.PASS;
            slots.set(0, held.consumeAndReturn(1, player));
            progress = 0; pending = false; lastTexture = recipe.texture().toString(); sync();
            player.sendOverlayMessage(Component.literal("Loom: 1 / " + recipe.count() + " materials"));
            return InteractionResult.SUCCESS;
        }
        LoomRecipes.Recipe recipe = LoomRecipes.find(input, level);
        if (recipe == null) return InteractionResult.PASS;
        if (!held.isEmpty() && ItemStack.isSameItemSameComponents(held, input) && input.getCount() < recipe.count())
        {
            ItemStack added = held.consumeAndReturn(1, player); input.grow(added.getCount()); sync();
            player.sendOverlayMessage(Component.literal("Loom: " + input.getCount() + " / " + recipe.count() + " materials"));
            return InteractionResult.SUCCESS;
        }
        if (!canPushManually() || !held.isEmpty() || input.getCount() != recipe.count() || pending || progress >= recipe.steps()) return InteractionResult.PASS;
        if (lastPushed > level.getGameTime()) lastPushed = 0;
        if (level.getGameTime() - lastPushed <= 20) return InteractionResult.PASS;
        lastPushed = level.getGameTime(); pending = true; sync();
        level.playSound(null, worldPosition, TFCSounds.LOOM_WEAVE.get(), SoundSource.BLOCKS, 1f,
            1f + (level.getRandom().nextFloat() - level.getRandom().nextFloat()) / 16f);
        player.sendOverlayMessage(Component.literal("Loom: " + (progress + 1) + " / " + recipe.steps() + " passes"));
        return InteractionResult.SUCCESS;
    }

    boolean poweredPush(ServerLevel level)
    {
        if (unresolved != null || pending || !slots.get(1).isEmpty()) return false;
        ItemStack input=slots.get(0);
        LoomRecipes.Recipe recipe=LoomRecipes.find(input,level);
        if (recipe==null || input.getCount()!=recipe.count() || progress>=recipe.steps()) return false;
        lastPushed=level.getGameTime(); pending=true; sync();
        level.playSound(null, worldPosition, TFCSounds.LOOM_WEAVE.get(), SoundSource.BLOCKS, 1f,
            1f + (level.getRandom().nextFloat() - level.getRandom().nextFloat()) / 16f);
        return true;
    }

    static void tick(Level world, BlockPos pos, BlockState state, LoomData loom)
    {
        if (!(world instanceof ServerLevel level) || loom.unresolved != null || !loom.pending) return;
        if (loom.lastPushed > level.getGameTime()) loom.lastPushed = level.getGameTime();
        if (level.getGameTime() - loom.lastPushed < 20) return;
        loom.pending = false;
        ItemStack input = loom.slots.get(0);
        LoomRecipes.Recipe recipe = LoomRecipes.find(input, level);
        if (recipe != null && input.getCount() == recipe.count() && loom.slots.get(1).isEmpty())
        {
            loom.progress++;
            if (loom.progress >= recipe.steps())
            {
                // Upstream passes an empty stack to the provider after clearing input.
                ItemStack output = recipe.result().apply(ItemStack.EMPTY, level);
                if (!output.isEmpty() && output.getCount() <= output.getMaxStackSize()) { loom.slots.set(0, ItemStack.EMPTY); loom.slots.set(1, output); }
                else loom.progress = recipe.steps() - 1;
            }
        }
        loom.sync();
    }

    Storage<ItemVariant> storage(Direction side)
    {
        if (side == null || !(level instanceof ServerLevel)) return null;
        final boolean insert = side.getAxis().isHorizontal();
        final boolean extract = side == Direction.DOWN;
        if (!insert && !extract) return null;
        final int slot = insert ? 0 : 1;
        return new SingleStackStorage() {
            @Override protected ItemStack getStack() { return slots.get(slot); }
            @Override protected void setStack(ItemStack value) { slots.set(slot, value); }
            @Override protected void onFinalCommit()
            {
                if (extract && slots.get(1).isEmpty()) { progress = 0; lastTexture = null; }
                if (insert && progress == 0 && level instanceof ServerLevel server)
                {
                    LoomRecipes.Recipe recipe = LoomRecipes.find(slots.get(0), server);
                    lastTexture = recipe == null ? null : recipe.texture().toString();
                }
                sync();
            }
            @Override protected boolean canInsert(ItemVariant variant)
            {
                if (!insert || unresolved != null || !slots.get(1).isEmpty() || pending) return false;
                ItemStack existing = slots.get(0), proposed = variant.toStack();
                return (existing.isEmpty() || ItemStack.isSameItemSameComponents(existing, proposed)) && LoomRecipes.find(proposed, (ServerLevel) level) != null;
            }
            @Override protected boolean canExtract(ItemVariant variant) { return extract && unresolved == null; }
            @Override protected int getCapacity(ItemVariant variant)
            {
                LoomRecipes.Recipe recipe = LoomRecipes.find(variant.toStack(), (ServerLevel) level);
                return insert && recipe != null ? Math.min(recipe.count(), variant.toStack().getMaxStackSize()) : super.getCapacity(variant);
            }
        };
    }

    @Override protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out);
        if (unresolved != null) out.store("inventory", CompoundTag.CODEC, unresolved);
        else ContainerHelper.saveAllItems(out, slots);
        out.putInt("progress", progress); out.putLong("lastPushed", lastPushed); out.putBoolean("loom_pending", pending);
        if (lastTexture != null) out.putString("lastTexture", lastTexture);
        if (level instanceof ServerLevel server)
        {
            LoomRecipes.Recipe recipe = unresolved == null ? LoomRecipes.find(slots.get(0),server) : null;
            out.putInt("loom_visual_max", recipe == null ? 0 : recipe.count());
            out.putInt("loom_visual_steps", recipe == null ? 0 : recipe.steps());
            if (recipe != null) out.putString("loom_visual_texture", recipe.texture().toString());
        }
    }
    @Override protected void loadAdditional(ValueInput in)
    {
        super.loadAdditional(in);
        unresolved = PotterySavedInventory.load(in, "inventory", slots);
        progress = Math.max(0, in.getIntOr("progress", 0));
        lastPushed = in.getLongOr("lastPushed", 0);
        lastTexture = in.getString("lastTexture").orElse(null);
        pending = in.getBooleanOr("loom_pending", false);
        visualMaxPieces = Math.max(0, in.getIntOr("loom_visual_max", 0));
        visualSteps = Math.max(0, in.getIntOr("loom_visual_steps", 0));
        visualRecipeTexture = in.getString("loom_visual_texture").orElse(null);
    }
    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state)
    {
        super.preRemoveSideEffects(pos, state);
        if (level instanceof ServerLevel server)
        {
            if (unresolved != null)
            {
                ItemStack recovery = new ItemStack(state.getBlock().asItem());
                CompoundTag data = new CompoundTag(); data.put("inventory", unresolved.copy()); data.putInt("progress", progress); data.putLong("lastPushed", lastPushed); if (lastTexture != null) data.putString("lastTexture", lastTexture);
                recovery.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(getType(), data));
                Block.popResource(server, pos, recovery);
            }
            else for (ItemStack stack : slots) Block.popResource(server, pos, stack.copyAndClear());
        }
    }
}

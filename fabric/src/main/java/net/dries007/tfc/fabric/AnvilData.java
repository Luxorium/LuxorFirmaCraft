/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

final class AnvilData extends BlockEntity
{
    static final int MAIN = 0, SECOND = 1, HAMMER = 2, FLUX = 3, SIZE = 4;
    final SimpleContainer inventory = new SimpleContainer(SIZE)
    {
        @Override public void setChanged()
        {
            super.setChanged();
            AnvilData.this.setChanged();
            if (!loading && level instanceof ServerLevel server)
                server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    };
    private List<CompoundTag> unresolved = new ArrayList<>();
    private boolean loading;
    private Identifier lastRecipe;

    AnvilData(BlockPos pos, BlockState state) { super(AnvilBlock.TYPE, pos, state); }
    boolean reserved(int slot) { return FirepitInventory.reserved(unresolved, slot); }
    int tier() { return getBlockState().getBlock() instanceof AnvilBlock block ? block.tier : 0; }

    List<RecipeHolder<AnvilRecipe>> options()
    {
        if (!(level instanceof ServerLevel server)) return List.of();
        var input = new AnvilRecipe.Input(inventory.getItem(MAIN), tier(), server.getSeed());
        if (input.stack().isEmpty()) return List.of();
        List<RecipeHolder<AnvilRecipe>> recipes = new ArrayList<>();
        for (RecipeHolder<?> holder : server.recipeAccess().getRecipes())
            if (holder.value() instanceof AnvilRecipe recipe && recipe.matches(input, server))
                recipes.add(new RecipeHolder<>(holder.id(), recipe));
        recipes.sort(Comparator.comparing(r -> r.id().identifier().toString()));
        return recipes;
    }

    RecipeHolder<AnvilRecipe> current()
    {
        if (!(level instanceof ServerLevel server)) return null;
        ItemStack stack = inventory.getItem(MAIN);
        Identifier selected = AnvilWorking.get(stack).recipe().orElse(null);
        if (selected == null) return null;
        ResourceKey<Recipe<?>> id = ResourceKey.create(Registries.RECIPE, selected);
        var holder = server.recipeAccess().byKey(id).orElse(null);
        return holder != null && holder.value() instanceof AnvilRecipe recipe ? new RecipeHolder<>(holder.id(), recipe) : null;
    }

    void selectDefault()
    {
        if (current() != null || !(level instanceof ServerLevel)) return;
        List<RecipeHolder<AnvilRecipe>> options = options();
        if (options.size() == 1) choose(options.getFirst());
        else if (lastRecipe != null)
            options.stream().filter(r -> r.id().identifier().equals(lastRecipe)).findFirst().ifPresent(this::choose);
    }

    void choose(RecipeHolder<AnvilRecipe> selected)
    {
        if (!(level instanceof ServerLevel server)) return;
        ItemStack stack = inventory.getItem(MAIN);
        if (!selected.value().matches(new AnvilRecipe.Input(stack, tier(), server.getSeed()), server)) return;
        Identifier id = selected.id().identifier();
        stack.set(AnvilWorking.TYPE, AnvilWorking.get(stack).choose(id, selected.value().target(server.getSeed())));
        lastRecipe = id;
        setChanged();
    }

    boolean insertHeld(Player player, InteractionHand hand)
    {
        ItemStack held = player.getItemInHand(hand);
        for (int slot : new int[]{FLUX, MAIN, SECOND})
        {
            if (reserved(slot) || slot == FLUX && !held.is(AnvilBlock.FLUX)) continue;
            ItemStack existing = inventory.getItem(slot);
            int limit = slot == FLUX ? 64 : 1;
            if (existing.isEmpty())
            {
                inventory.setItem(slot, held.split(Math.min(limit, held.getCount())));
                if (slot == MAIN) selectDefault();
                return true;
            }
            if (slot == FLUX && ItemStack.isSameItemSameComponents(existing, held) && existing.getCount() < limit)
            {
                int count = Math.min(held.getCount(), limit - existing.getCount());
                existing.grow(count); held.shrink(count); inventory.setChanged(); return true;
            }
        }
        return false;
    }

    void work(ServerPlayer player, AnvilStep step)
    {
        if (!(level instanceof ServerLevel server) || reserved(MAIN)) return;
        selectDefault();
        ItemStack stack = inventory.getItem(MAIN), hammer = inventory.getItem(HAMMER);
        InteractionHand hand = null;
        if (!hammer.is(AnvilBlock.HAMMER))
        {
            hammer = player.getMainHandItem(); hand = InteractionHand.MAIN_HAND;
            if (!hammer.is(AnvilBlock.HAMMER)) { hammer = player.getOffhandItem(); hand = InteractionHand.OFF_HAND; }
        }
        if (!hammer.is(AnvilBlock.HAMMER)) { player.sendSystemMessage(Component.translatable("tfc.tooltip.hammer_required_to_work")); return; }
        AnvilWorking work = AnvilWorking.get(stack);
        if (work.steps().total() == 0 && work.work() == 0 && step.step() < 0) return;
        RecipeHolder<AnvilRecipe> selected = current();
        if (selected == null) return;
        if (!selected.value().matches(new AnvilRecipe.Input(stack, tier(), server.getSeed()), server))
        {
            player.sendSystemMessage(Component.translatable("tfc.tooltip.anvil_is_too_low_tier_to_work"));
            return;
        }
        if (!hotEnough(server, stack, false)) { player.sendSystemMessage(Component.translatable("tfc.tooltip.not_hot_enough_to_work")); return; }
        work = work.add(step, step.step());
        stack.set(AnvilWorking.TYPE, work);
        if (hand != null) hammer.hurtAndBreak(1, player, hand);
        else hammer.hurtAndBreak(1, server, player, broken -> {});
        if (work.work() < 0 || work.work() > AnvilStep.LIMIT)
        {
            inventory.setItem(MAIN, ItemStack.EMPTY);
            server.playSound(null, worldPosition, SoundEvents.ANVIL_DESTROY, SoundSource.PLAYERS, 0.4f, 1);
            return;
        }
        effects(server);
        AnvilRecipe recipe = selected.value();
        if (recipe.workMatches(work.work(), server.getSeed()) && work.matches(recipe.rules()))
        {
            ItemStack result = recipe.assemble(new AnvilRecipe.Input(stack, tier(), server.getSeed()));
            preserveHeat(server, result, stack);
            if (recipe.applyBonus())
            {
                int optimal = AnvilRule.calculateOptimalStepsToTarget(recipe.target(server.getSeed()), recipe.rules());
                final ForgingBonus.Grade grade = ForgingBonus.Grade.byRatio((float) work.steps().total() / optimal);
                ForgingBonus.set(result, grade, player);
                if (grade == ForgingBonus.Grade.PERFECT) StoneAdvancements.generic(player, "perfectly_forged");
            }
            inventory.setItem(MAIN, result);
        }
        inventory.setChanged();
    }

    boolean workRemotely(AnvilStep step, int movement, boolean forceCompletion)
    {
        if (!(level instanceof ServerLevel server) || reserved(MAIN)) return false;
        ItemStack stack=inventory.getItem(MAIN);
        AnvilWorking work=AnvilWorking.get(stack);
        if (work.steps().total()==0 && work.work()==0 && movement<0) return false;
        RecipeHolder<AnvilRecipe> selected=current();
        if (selected==null) return true;
        AnvilRecipe recipe=selected.value();
        AnvilRecipe.Input input=new AnvilRecipe.Input(stack,tier(),server.getSeed());
        if (!recipe.matches(input,server) || !hotEnough(server,stack,false)) return false;
        if (forceCompletion)
        {
            int target=recipe.target(server.getSeed()), cursor=work.work();
            if ((movement>0 && cursor>target) || (movement<0 && cursor<target)) movement=-movement;
            if ((movement>0 && cursor+movement>target) || (movement<0 && cursor+movement<target)) movement=target-cursor;
        }
        work=work.add(step,movement); stack.set(AnvilWorking.TYPE,work);
        if (work.work()<0 || work.work()>AnvilStep.LIMIT)
        {
            inventory.setItem(MAIN,ItemStack.EMPTY);
            server.playSound(null,worldPosition,SoundEvents.ANVIL_DESTROY,SoundSource.PLAYERS,.4f,1f);
            return true;
        }
        effects(server);
        if (recipe.workMatches(work.work(), server.getSeed()) && work.matches(recipe.rules()))
        {
            ItemStack result=recipe.assemble(new AnvilRecipe.Input(stack,tier(),server.getSeed()));
            preserveHeat(server,result,stack); inventory.setItem(MAIN,result);
        }
        inventory.setChanged();
        return true;
    }

    /** Success when welded, fail when the inputs match a recipe that cannot be welded now, and pass otherwise. */
    InteractionResult weld(ServerPlayer player, boolean inWorld)
    {
        if (!(level instanceof ServerLevel server) || reserved(MAIN) || reserved(SECOND) || reserved(FLUX)) return InteractionResult.PASS;
        ItemStack left = inventory.getItem(MAIN), right = inventory.getItem(SECOND);
        if (left.isEmpty() || right.isEmpty()) return InteractionResult.PASS;
        var input = new WeldingRecipe.Input(left, right);
        var holder = server.recipeAccess().getRecipeFor(WeldingRecipe.TYPE, input, server).orElse(null);
        if (holder == null) return InteractionResult.PASS;
        WeldingRecipe recipe = holder.value();
        if (tier() < recipe.tier()) { player.sendSystemMessage(Component.translatable("tfc.tooltip.anvil_is_too_low_tier_to_weld")); return InteractionResult.FAIL; }
        if (!hotEnough(server, left, true) || !hotEnough(server, right, true)) { player.sendSystemMessage(Component.translatable("tfc.tooltip.not_hot_enough_to_weld")); return InteractionResult.FAIL; }
        if (!inventory.getItem(FLUX).is(AnvilBlock.FLUX)) { player.sendSystemMessage(Component.translatable("tfc.tooltip.no_flux_to_weld")); return InteractionResult.FAIL; }
        ItemStack output = recipe.assemble(input);
        preserveHeat(server, output, left, right);
        inventory.setItem(MAIN, output);
        inventory.setItem(SECOND, ItemStack.EMPTY);
        inventory.removeItem(FLUX, 1);
        if (inWorld)
        {
            sparks(server, 8);
            server.playSound(null, worldPosition, SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.6f, 1);
        }
        else effects(server);
        return InteractionResult.SUCCESS;
    }

    /** Every side reaches every slot. An item that was never worked leaves without its plan. */
    Storage<ItemVariant> itemStorage(Direction side)
    {
        final List<SingleStackStorage> slots = new ArrayList<>();
        for (int index = 0; index < SIZE; index++)
        {
            final int slot = index;
            slots.add(new SingleStackStorage()
            {
                @Override protected ItemStack getStack()
                {
                    final ItemStack stack = inventory.getItem(slot).copy();
                    AnvilWorking.clearIfUnworked(stack);
                    return stack;
                }
                @Override protected void setStack(ItemStack stack)
                {
                    inventory.setItem(slot, stack);
                }
                @Override protected int getCapacity(ItemVariant variant) { return slot == FLUX ? Math.min(64, super.getCapacity(variant)) : 1; }
                @Override protected boolean canInsert(ItemVariant variant)
                {
                    return !reserved(slot) && (slot != HAMMER || variant.toStack().is(AnvilBlock.HAMMER)) && (slot != FLUX || variant.toStack().is(AnvilBlock.FLUX));
                }
                @Override protected boolean canExtract(ItemVariant variant) { return !reserved(slot); }
            });
        }
        return new CombinedStorage<>(slots);
    }

    private static boolean hotEnough(ServerLevel level, ItemStack stack, boolean welding)
    {
        Metals.Heat heat = Metals.heat(stack);
        if (heat == null) return true;
        return temperature(level, stack) >= (welding ? heat.weldingTemperature() : heat.forgingTemperature());
    }
    private static float temperature(ServerLevel level, ItemStack stack)
    {
        HeatComponent heat = stack.get(HeatComponent.TYPE);
        return heat == null ? 0 : heat.temperature(stack, CalendarSystem.playerTicks(level));
    }
    private static void preserveHeat(ServerLevel level, ItemStack output, ItemStack... inputs)
    {
        float value = temperature(level, output);
        final float initial = value;
        for (ItemStack input : inputs) value = Math.max(value, temperature(level, input));
        if (value > initial) HeatComponent.setTemperature(output, level, value);
    }
    private void effects(ServerLevel server)
    {
        server.playSound(null, worldPosition, AnvilBlock.HIT, SoundSource.PLAYERS, 0.4f, 1);
        sparks(server, 5);
    }
    private void sparks(ServerLevel server, int count)
    {
        var random = server.getRandom();
        server.sendParticles(Particles.SPARK, worldPosition.getX() + 0.2 + random.nextDouble() * 0.6,
            worldPosition.getY() + 0.8 + random.nextDouble() * 0.2,
            worldPosition.getZ() + 0.2 + random.nextDouble() * 0.6, count, 0, 0, 0, 0.2);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) { return saveCustomOnly(registries); }

    @Override protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, inventory.getItems());
        FirepitInventory.save(out, unresolved);
        if (lastRecipe != null) out.putString("lastRecipe", lastRecipe.toString());
    }
    @Override protected void loadAdditional(ValueInput in)
    {
        super.loadAdditional(in);
        loading = true;
        try
        {
            inventory.clearContent();
            unresolved = FirepitInventory.load(in, inventory.getItems());
            lastRecipe = Identifier.tryParse(in.getStringOr("lastRecipe", ""));
        }
        finally { loading = false; }
    }
    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state)
    {
        super.preRemoveSideEffects(pos, state);
        if (level instanceof ServerLevel server)
        {
            AnvilWorking.clearIfUnworked(inventory.getItem(MAIN));
            for (ItemStack stack : inventory.getItems()) Block.popResource(server, pos, stack.copyAndClear());
            if (!unresolved.isEmpty())
            {
                ItemStack recovery = new ItemStack(state.getBlock());
                recovery.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(AnvilBlock.TYPE, FirepitInventory.salvage(unresolved)));
                Block.popResource(server, pos, recovery);
                unresolved.clear();
            }
        }
    }
}

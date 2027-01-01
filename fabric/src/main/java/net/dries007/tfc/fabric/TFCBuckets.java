/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorageUtil;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

final class TFCBuckets
{
    static void register()
    {
        TFCBucketConfig.register();
        for (String name : new String[] {"wooden_bucket", "metal/bucket/red_steel", "metal/bucket/blue_steel"})
        {
            final Bucket item = (Bucket) LFC.item(name, p -> new Bucket(p, name));
            FluidStorage.ITEM.registerForItems((stack, context) -> new Storage(context, item), item);
        }
    }
    static final class Bucket extends Item
    {
        final String path;
        final TagKey<Fluid> usable;
        final Identifier emptyModel, filledModel;
        Bucket(Properties props, String path)
        {
            super(props); this.path = path;
            usable = TagKey.create(Registries.FLUID, LFC.id("usable_in_" + (path.equals("wooden_bucket") ? "wooden" : path.substring(path.lastIndexOf('/') + 1)) + "_bucket"));
            emptyModel = LFC.id(path); filledModel = LFC.id(path + "_filled");
        }
        int capacityMb() { return path.equals("wooden_bucket") ? TFCBucketConfig.get().woodenCapacity() : TFCBucketConfig.get().metalCapacity(); }
        long capacity() { return (FluidConstants.BUCKET / 1000) * (long) capacityMb(); }
        boolean sources() { return path.equals("wooden_bucket") ? TFCBucketConfig.get().woodenSources() : TFCBucketConfig.get().metalSources(); }
        boolean accepts(FluidVariant v) { return !v.isBlank() && v.getFluid().builtInRegistryHolder().is(usable); }
        boolean setContent(ItemStack stack, FluidVariant fluid, long amount)
        {
            final boolean wasFilled = PotteryJug.content(stack).amount() > 0;
            final int previous = stack.getOrDefault(DataComponents.MAX_STACK_SIZE, 64);
            final CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
            final int oldMax = custom == null ? 64 : custom.copyTag().getIntOr("tfc:bucket_previous_max_stack", 64);
            if (!PotteryJug.setContent(stack, fluid, amount, capacityMb(), emptyModel, filledModel, false)) return false;
            if (amount > 0 && !wasFilled) CustomData.update(DataComponents.CUSTOM_DATA, stack, t -> t.putInt("tfc:bucket_previous_max_stack", previous));
            stack.set(DataComponents.MAX_STACK_SIZE, amount > 0 ? 1 : Math.clamp(oldMax, 1, 99));
            if (amount == 0) CustomData.update(DataComponents.CUSTOM_DATA, stack, t -> t.remove("tfc:bucket_previous_max_stack"));
            return true;
        }
        @Override public Component getName(ItemStack stack)
        {
            final var content = PotteryJug.content(stack);
            return content.variant().isBlank() ? super.getName(stack) : Component.translatable(getDescriptionId() + ".filled", PotteryJug.fluidName(content.variant().getFluid()));
        }
        @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag)
        {
            final var content = PotteryJug.content(stack);
            if (!content.variant().isBlank()) lines.accept(Component.translatable("tfc.tooltip.fluid_units_and_capacity_of", PotteryJug.millibuckets(content.amount()), capacityMb(), PotteryJug.fluidName(content.variant().getFluid())));
        }
        @Override public boolean isBarVisible(ItemStack stack) { return !PotteryJug.content(stack).variant().isBlank(); }
        @Override public int getBarWidth(ItemStack stack)
        {
            final long amount = PotteryJug.content(stack).amount(), cap = capacity();
            return amount <= 0 ? 0 : cap <= 0 || amount >= cap ? 13 : (int) Math.clamp(13 * amount / cap, 1, 13);
        }
        @Override public int getBarColor(ItemStack stack)
        {
            final var content = PotteryJug.content(stack);
            return content.variant().isBlank() ? 0xffffff : FluidVariantAttributes.getAssociatedColor(content.variant()) & 0xffffff;
        }
        @Override public InteractionResult use(Level level, Player player, InteractionHand hand)
        {
            if (PotteryJug.content(player.getItemInHand(hand)).blocked()) return InteractionResult.FAIL;
            final BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
            if (level instanceof ServerLevel server && hit.getType() == HitResult.Type.BLOCK && transfer(server, player, hand, hit)) return InteractionResult.SUCCESS;
            return InteractionResult.PASS;
        }
        boolean transfer(ServerLevel level, Player player, InteractionHand hand, BlockHitResult hit)
        {
            final var pos = hit.getBlockPos();
            if (!level.mayInteract(player, pos)) return false;
            final var state = level.getBlockState(pos);
            final var content = PotteryJug.content(player.getItemInHand(hand));
            final var context = ContainerItemContext.forPlayerInteraction(player, hand);
            final var storage = context.find(FluidStorage.ITEM);
            if (storage == null) return false;
            if (content.amount() == 0 && state.getFluidState().isSource() && state.getBlock() instanceof BucketPickup pickup)
            {
                final FluidVariant v = FluidVariant.of(state.getFluidState().getType());
                if (accepts(v)) try (Transaction tx = Transaction.openOuter())
                {
                    if (storage.insert(v, FluidConstants.BUCKET, tx) > 0 && !pickup.pickupBlock(player, level, pos, state).isEmpty())
                    { tx.commit(); level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.PLAYERS, 1, 1); return true; }
                }
            }
            if (content.amount() > 0 && content.variant().getFluid() instanceof FlowingFluid flowing)
            {
                var dest = pos;
                var target = state;
                final Fluid fluid = content.variant().getFluid();
                if (!(target.isAir() || target.canBeReplaced(fluid) || (sources() && target.getBlock() instanceof LiquidBlockContainer c && c.canPlaceLiquid(player, level, dest, target, fluid.defaultFluidState()))))
                { dest = pos.relative(hit.getDirection()); target = level.getBlockState(dest); }
                if (level.mayInteract(player, dest) && player.mayUseItemAt(dest, hit.getDirection(), player.getItemInHand(hand)) && (target.isAir() || target.canBeReplaced(fluid) || (sources() && target.getBlock() instanceof LiquidBlockContainer c && c.canPlaceLiquid(player, level, dest, target, fluid.defaultFluidState()))))
                {
                    try (Transaction tx = Transaction.openOuter())
                    {
                        if (storage.extract(content.variant(), content.amount(), tx) != content.amount()) return false;
                        if (level.environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.WATER_EVAPORATES, dest) && fluid.defaultFluidState().is(FluidTags.WATER))
                        {
                            tx.commit();
                            level.playSound(null, dest, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5f, 2.6f);
                            return true;
                        }
                        if (target.getBlock() instanceof LiquidBlockContainer c && sources() && content.amount() >= FluidConstants.BUCKET && c.canPlaceLiquid(player, level, dest, target, fluid.defaultFluidState()))
                        { if (!c.placeLiquid(level, dest, target, fluid.defaultFluidState())) return false; }
                        else
                        {
                            if (sources() && content.amount() >= FluidConstants.BUCKET)
                            {
                                if (!target.getFluidState().isSourceOfType(fluid) && !level.setBlock(dest, fluid.defaultFluidState().createLegacyBlock(), 3)) return false;
                            }
                            else if (target.getFluidState().getType() != fluid && !level.setBlock(dest, flowing.getFlowing(1).createLegacyBlock(), 3)) return false;
                        }
                        tx.commit(); level.playSound(null, dest, SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 1, 1); return true;
                    }
                }
            }
            final var other = FluidStorage.SIDED.find(level, pos, hit.getDirection());
            return other != null && FluidStorageUtil.interactWithFluidStorage(other, player, hand);
        }
    }
    private static final class Storage implements SingleSlotStorage<FluidVariant>
    {
        final ContainerItemContext context; final Bucket item;
        Storage(ContainerItemContext context, Bucket item) { this.context = context; this.item = item; }
        ItemStack stack() { ItemVariant v = context.getItemVariant(); return v.isOf(item) ? v.toStack() : ItemStack.EMPTY; }
        @Override public long insert(FluidVariant v, long max, TransactionContext tx)
        {
            StoragePreconditions.notBlankNotNegative(v, max); final ItemStack s = stack(); final var c = PotteryJug.content(s);
            if (s.isEmpty() || c.blocked() || !item.accepts(v) || (!c.variant().isBlank() && !c.variant().equals(v))) return 0;
            long n = Math.min(max, Math.max(0, item.capacity() - c.amount()));
            return n > 0 && item.setContent(s, v, c.amount() + n) && context.exchange(ItemVariant.of(s), 1, tx) == 1 ? n : 0;
        }
        @Override public long extract(FluidVariant v, long max, TransactionContext tx)
        {
            StoragePreconditions.notBlankNotNegative(v, max); final ItemStack s = stack(); final var c = PotteryJug.content(s);
            if (s.isEmpty() || c.blocked() || !c.variant().equals(v)) return 0;
            long n = Math.min(max, c.amount());
            return n > 0 && item.setContent(s, v, c.amount() - n) && context.exchange(ItemVariant.of(s), 1, tx) == 1 ? n : 0;
        }
        @Override public boolean isResourceBlank() { return getResource().isBlank(); }
        @Override public FluidVariant getResource() { return PotteryJug.content(stack()).variant(); }
        @Override public long getAmount() { return PotteryJug.content(stack()).amount(); }
        @Override public long getCapacity() { return Math.max(item.capacity(), getAmount()); }
    }
    private TFCBuckets() {}
}

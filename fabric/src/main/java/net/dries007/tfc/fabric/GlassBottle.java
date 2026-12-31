/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.dries007.tfc.fabric.util.data.Drinkable;

final class GlassBottle extends Item
{
    private static final String PREVIOUS_MAX = "tfc:glass_bottle_previous_max_stack";
    private final String name;
    private final int defaultCapacityMb;
    private final float defaultBreakChance;
    private final Identifier emptyModel, filledModel;

    GlassBottle(Properties properties, String name, int capacityMb, float breakChance)
    {
        super(properties);
        this.name = name;
        this.defaultCapacityMb = capacityMb;
        this.defaultBreakChance = breakChance;
        emptyModel = LFC.id(name);
        filledModel = LFC.id(name + "_filled");
    }

    int capacityMb() { return JugConfig.get().bottleCapacity(name, defaultCapacityMb); }
    long capacity() { return (FluidConstants.BUCKET / 1000) * (long) capacityMb(); }

    boolean setContent(ItemStack stack, FluidVariant resource, long amount)
    {
        final boolean wasFilled = PotteryJug.content(stack).amount() > 0;
        final int oldMax = stack.getOrDefault(DataComponents.MAX_STACK_SIZE, 64);
        final CustomData oldCustom = stack.get(DataComponents.CUSTOM_DATA);
        final int previousMax = oldCustom == null ? 64 : oldCustom.copyTag().getIntOr(PREVIOUS_MAX, 64);
        if (!PotteryJug.setContent(stack, resource, amount, capacityMb(), emptyModel, filledModel, false)) return false;
        if (amount > 0)
        {
            if (!wasFilled) CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(PREVIOUS_MAX, oldMax));
            stack.set(DataComponents.MAX_STACK_SIZE, 1);
        }
        else
        {
            stack.set(DataComponents.MAX_STACK_SIZE, Math.clamp(previousMax, 1, 99));
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove(PREVIOUS_MAX));
        }
        return true;
    }

    @Override public Component getName(ItemStack stack)
    {
        final var content = PotteryJug.content(stack);
        return content.variant().isBlank() ? super.getName(stack)
            : Component.translatable(getDescriptionId() + ".filled", PotteryJug.fluidName(content.variant().getFluid()));
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag)
    {
        super.appendHoverText(stack, context, display, lines, flag);
        final var content = PotteryJug.content(stack);
        if (!content.variant().isBlank())
            lines.accept(Component.translatable("tfc.tooltip.fluid_units_and_capacity_of", PotteryJug.millibuckets(content.amount()), capacityMb(), PotteryJug.fluidName(content.variant().getFluid())));
    }

    @Override public boolean isBarVisible(ItemStack stack) { return !PotteryJug.content(stack).variant().isBlank(); }
    @Override public int getBarWidth(ItemStack stack)
    {
        long amount = PotteryJug.content(stack).amount(), capacity = capacity();
        return amount <= 0 ? 0 : capacity <= 0 || amount >= capacity ? 13 : (int) Math.clamp(13 * amount / capacity, 1, 13);
    }
    @Override public int getBarColor(ItemStack stack)
    {
        final var content = PotteryJug.content(stack);
        return content.variant().isBlank() ? 0xffffff : FluidVariantAttributes.getAssociatedColor(content.variant()) & 0xffffff;
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand)
    {
        final ItemStack stack = player.getItemInHand(hand);
        final var content = PotteryJug.content(stack);
        if (content.blocked()) return InteractionResult.FAIL;
        final BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (hit.getType() == HitResult.Type.BLOCK && level instanceof net.minecraft.server.level.ServerLevel server
            && JugWorldTransfer.transfer(server, player, hand, hit)) return InteractionResult.SUCCESS;
        if (content.variant().isBlank())
        {
            level.playSound(player, player.blockPosition(), JugSounds.BLOW, SoundSource.PLAYERS, 1f, 1.3f + (float) player.getLookAngle().y() / 2f);
            return InteractionResult.SUCCESS;
        }
        if (stack.getCount() != 1) return InteractionResult.FAIL;
        if (player.isShiftKeyDown())
        {
            if (!level.isClientSide())
            {
                setContent(stack, FluidVariant.blank(), 0);
                level.playSound(null, player.blockPosition(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.5f, 1.2f);
            }
            return InteractionResult.CONSUME;
        }
        final Drinkable drinkable = Drinkable.get(content.variant().getFluid());
        if (drinkable == null) return InteractionResult.PASS;
        if (Survival.thirst(player) >= 100f && !drinkable.mayDrinkWhenFull() || content.amount() < FluidConstants.BUCKET / 1000) return InteractionResult.FAIL;
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override public ItemUseAnimation getUseAnimation(ItemStack stack) { return ItemUseAnimation.DRINK; }
    @Override public int getUseDuration(ItemStack stack, LivingEntity entity) { return 32; }

    @Override public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity)
    {
        final var content = PotteryJug.content(stack);
        if (!(level instanceof net.minecraft.server.level.ServerLevel) || stack.getCount() != 1 || content.blocked() || content.variant().isBlank()) return stack;
        final long perMb = FluidConstants.BUCKET / 1000;
        final long wholeMb = Math.min(100, content.amount() / perMb);
        if (wholeMb <= 0 || !setContent(stack, content.variant(), content.amount() - wholeMb * perMb)) return stack;
        final Drinkable drinkable = Drinkable.get(content.variant().getFluid());
        if (entity instanceof Player player && drinkable != null) drinkable.onDrink(player, (int) wholeMb);
        if (entity.getRandom().nextFloat() < JugConfig.get().bottleBreak(name, defaultBreakChance))
        {
            stack.shrink(1);
            level.playSound(null, entity.blockPosition(), JugSounds.CERAMIC_BREAK, SoundSource.PLAYERS, 1f, 1f);
        }
        return stack;
    }
}

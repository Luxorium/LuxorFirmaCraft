/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/** The empty and glass-bearing variants share upstream's 40 tick working animation. */
public final class BlowpipeItem extends Item
{
    private final boolean loaded;
    public BlowpipeItem(Properties properties, boolean loaded) { super(properties); this.loaded = loaded; }
    public static boolean loaded(ItemStack stack) { return stack.getItem() instanceof BlowpipeItem pipe && pipe.loaded; }
    /** Right-clicking an empty pipe with a glass batch in the inventory gathers the glass. */
    @Override public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack carried, net.minecraft.world.inventory.Slot slot,
        net.minecraft.world.inventory.ClickAction action, Player player, net.minecraft.world.entity.SlotAccess access)
    {
        if (loaded || action != net.minecraft.world.inventory.ClickAction.SECONDARY || stack.getCount() != 1 || !GlassBatchRecipe.isBatch(carried) || !slot.allowModification(player)) return false;
        slot.set(GlassBatchRecipe.load(stack, carried));
        carried.shrink(1);
        return true;
    }
    @Override public int getUseDuration(ItemStack stack, LivingEntity entity) { return 40; }
    @Override public ItemUseAnimation getUseAnimation(ItemStack stack) { return ItemUseAnimation.SPYGLASS; }

    static GlassOperation operation(Player player, InteractionHand hand)
    {
        ItemStack other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        return other.isEmpty() ? GlassOperation.byId(LFC.id(player.getLookAngle().y() < -0.95 ? "stretch" : "blow"))
            : GlassOperation.forItem(other, GlassOperation.Kind.TOOL);
    }
    private static boolean hot(ItemStack stack, long tick, GlassOperation op)
    {
        HeatComponent heat = stack.get(HeatComponent.TYPE);
        return heat != null && op != null && heat.temperature(stack, tick) > op.minimumTemperature();
    }
    @Override public InteractionResult use(Level level, Player player, InteractionHand hand)
    {
        if (!loaded) return ItemUtils.startUsingInstantly(level, player, hand);
        final GlassOperations glass = player.getItemInHand(hand).getOrDefault(GlassOperations.TYPE, GlassOperations.EMPTY);
        if (glass.batch().isEmpty() || glass.steps().size() >= GlassOperations.LIMIT) return InteractionResult.PASS;
        GlassOperation op = operation(player, hand);
        if (op == null) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && !hot(player.getItemInHand(hand), CalendarSystem.playerTicks(server), op))
        {
            player.sendOverlayMessage(Component.translatable("tfc.tooltip.glass.not_hot_enough"));
            return InteractionResult.FAIL;
        }
        return ItemUtils.startUsingInstantly(level, player, hand);
    }
    @Override public InteractionResult useOn(UseOnContext context)
    {
        if (!loaded || context.getPlayer() == null || !(context.getLevel() instanceof ServerLevel level)) return InteractionResult.PASS;
        Player player = context.getPlayer(); BlockPos clicked = context.getClickedPos();
        BlockPos center = clicked.relative(context.getClickedFace());
        boolean basin = GlassPour.validBasin(level, center);
        boolean table = context.getClickedFace() == Direction.UP && level.getBlockState(clicked).is(GlassPour.TABLE)
            && level.getBlockState(center).isAir();
        if (!basin && !table) return InteractionResult.PASS;
        ItemStack held = context.getItemInHand(); ItemStack probe = held.copy();
        GlassOperation op = GlassOperation.byId(LFC.id(basin ? "basin_pour" : "table_pour"));
        if (op == null) return InteractionResult.PASS;
        GlassOperations before = probe.getOrDefault(GlassOperations.TYPE, GlassOperations.EMPTY);
        GlassOperations after = before.append(op.id());
        if (after == before) return InteractionResult.PASS;
        probe.set(GlassOperations.TYPE, after);
        GlassworkingRecipe.Input input = new GlassworkingRecipe.Input(probe);
        ItemStack result = level.recipeAccess().getRecipeFor(GlassworkingRecipe.TYPE, input, level)
            .map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
        if (result.isEmpty()) return InteractionResult.PASS;
        if (!hot(held, CalendarSystem.playerTicks(level), op))
        {
            player.sendOverlayMessage(Component.translatable("tfc.tooltip.glass.not_hot_enough"));
            return InteractionResult.FAIL;
        }
        if (!level.mayInteract(player, clicked) || !level.mayInteract(player, center)
            || !player.mayUseItemAt(center, context.getClickedFace(), held) || !GlassPour.pour(level, center, result, basin)) return InteractionResult.PASS;
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)
            StoneAdvancements.generic(serverPlayer, basin ? "basin_pour" : "table_pour");
        boolean ceramic = held.is(LFC.item("ceramic_blowpipe_with_glass"));
        player.setItemInHand(context.getHand(), ceramic && player.getRandom().nextFloat() < .1f ? ItemStack.EMPTY :
            new ItemStack(LFC.item(ceramic ? "ceramic_blowpipe" : "blowpipe")));
        return InteractionResult.SUCCESS;
    }
    @Override public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int ticksLeft)
    {
        if (!loaded || !(level instanceof ServerLevel server) || !(entity instanceof Player player) || ticksLeft % 30 != 0) return;
        final GlassOperation op = operation(player, player.getUsedItemHand());
        if (op != null) BuiltInRegistries.SOUND_EVENT.getOptional(op.sound()).ifPresent(sound ->
            server.playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, 1f, .8f + (float) player.getLookAngle().y() / 2f));
    }
    @Override public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity)
    {
        if (!loaded || !(entity instanceof Player player) || !(level instanceof ServerLevel server)) return stack;
        GlassOperation op = operation(player, player.getUsedItemHand());
        // The other hand can change mid-use. The final tool must have been usable
        // at the start, even if the glass cooled below its threshold during the step.
        if (!hot(stack, CalendarSystem.playerTicks(server) - getUseDuration(stack, player), op)) return stack;
        GlassOperations previous = stack.getOrDefault(GlassOperations.TYPE, GlassOperations.EMPTY);
        GlassOperations changed = previous.append(op.id());
        if (changed == previous) return stack;
        stack.set(GlassOperations.TYPE, changed);
        GlassworkingRecipe.Input input = new GlassworkingRecipe.Input(stack);
        ItemStack result = server.recipeAccess().getRecipeFor(GlassworkingRecipe.TYPE, input, server)
            .map(holder -> holder.value().assemble(input)).orElse(ItemStack.EMPTY);
        ItemStack remainder = stack;
        if (!result.isEmpty())
        {
            boolean ceramic = stack.is(LFC.item("ceramic_blowpipe_with_glass"));
            boolean broken = ceramic && player.getRandom().nextFloat() < .1f;
            remainder = broken ? ItemStack.EMPTY : new ItemStack(LFC.item(ceramic ? "ceramic_blowpipe" : "blowpipe"));
            if (!player.getInventory().add(result)) player.drop(result, false, net.minecraft.util.Prediction.SERVER_ONLY);
            level.playSound(null, player.blockPosition(), broken ? SoundEvents.ITEM_BREAK.value() : SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS);
        }
        player.awardStat(Stats.ITEM_USED.get(stack.getItem()));
        for (String name : new String[]{"blowpipe", "ceramic_blowpipe", "blowpipe_with_glass", "ceramic_blowpipe_with_glass"})
            player.getCooldowns().addCooldown(new ItemStack(LFC.item(name)), 20);
        return remainder;
    }
}

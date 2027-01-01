/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import net.dries007.tfc.fabric.util.data.Deposit;

public final class OrePan extends Item
{
    public static boolean isPan(ItemStack stack) { return stack.getItem() instanceof OrePan || stack.getItem() instanceof Empty; }

    private static final SoundEvent PANNING = SoundEvent.createVariableRangeEvent(LFC.id("item.pan.use"));
    static final int USE_TIME = 120;
    // Old Fabric saves encoded the input in the item model. Never use a model to choose new loot.
    private static final Map<Identifier, Block> LEGACY_MODELS = new HashMap<>();

    record Contents(ItemStack stack)
    {
        @Override public boolean equals(Object other) { return other instanceof Contents contents && ItemStack.matches(stack, contents.stack); }
        @Override public int hashCode() { return ItemStack.hashItemAndComponents(stack); }
    }

    static final DataComponentType<Contents> DEPOSIT = DataComponentType.<Contents>builder()
        .persistent(ItemStack.CODEC.xmap(Contents::new, Contents::stack))
        .networkSynchronized(ItemStack.STREAM_CODEC.map(Contents::new, Contents::stack)).build();

    static Deposit definition(ItemStack pan)
    {
        final Contents contents = pan.get(DEPOSIT);
        if (contents != null) return Deposit.get(contents.stack());
        final Block legacy = LEGACY_MODELS.get(pan.get(DataComponents.ITEM_MODEL));
        return legacy == null ? null : Deposit.get(new ItemStack(legacy));
    }

    static void register()
    {
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LFC.id("deposit"), DEPOSIT);
        Registry.register(BuiltInRegistries.SOUND_EVENT, PANNING.location(), PANNING);
        for (String ore : Ores.DEPOSITS)
        {
            for (String rock : Stone.ROCKS)
            {
                final Block deposit = LFC.block("deposit/" + ore + "/" + rock, p -> new Block(p.mapColor(MapColor.STONE).sound(BlockSoundSets.GRAVEL).strength(Stone.hardness(rock, 2f))));
                final Identifier model = LFC.id("pan/" + ore + "/" + rock);
                LEGACY_MODELS.put(model, deposit);
            }
        }
        LFC.item("pan/empty", Empty::new);
        LFC.item("pan/filled", OrePan::new);
    }

    private static final class Empty extends Item
    {
        private Empty(Properties properties)
        {
            super(properties);
        }

        @Override
        public InteractionResult useOn(UseOnContext context)
        {
            final Player player = context.getPlayer();
            final Level level = context.getLevel();
            final BlockPos pos = context.getClickedPos();
            if (player == null || !level.mayInteract(player, pos)) return InteractionResult.PASS;
            final ItemStack deposit = new ItemStack(level.getBlockState(pos).getBlock());
            if (deposit.isEmpty() || Deposit.get(deposit) == null) return InteractionResult.PASS;
            if (level instanceof ServerLevel && level.destroyBlock(pos, false, player))
            {
                final ItemStack filled = new ItemStack(LFC.item("pan/filled"));
                filled.set(DEPOSIT, new Contents(deposit));
                context.getItemInHand().consume(1, player);
                player.getInventory().placeItemBackInInventory(filled, Prediction.SERVER_ONLY);
            }
            return InteractionResult.SUCCESS;
        }
    }

    private OrePan(Properties properties)
    {
        super(properties.stacksTo(1));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand)
    {
        if (hand != InteractionHand.MAIN_HAND || definition(player.getItemInHand(hand)) == null) return InteractionResult.PASS;
        if (level.getFluidState(player.blockPosition()).is(SpawnFauna.ANY_WATER)) return ItemUtils.startUsingInstantly(level, player, hand);
        if (level instanceof ServerLevel) player.sendOverlayMessage(Component.translatable("tfc.tooltip.pan.water"));
        return InteractionResult.PASS;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity)
    {
        return USE_TIME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag flag)
    {
        final Contents contents = stack.get(DEPOSIT);
        if (contents != null) tooltip.accept(Component.translatable("tfc.tooltip.pan.contents").append(contents.stack().getHoverName()));
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int countLeft)
    {
        if (level instanceof ServerLevel && countLeft % 16 == 0)
        {
            level.playSound(null, entity, PANNING, SoundSource.PLAYERS, 1f, 1f);
        }
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity)
    {
        final Deposit definition = definition(stack);
        final ResourceKey<LootTable> key = definition == null ? null : definition.lootTable();
        if (key != null && level instanceof ServerLevel server && entity instanceof Player player)
        {
            final LootTable table = server.getServer().reloadableRegistries().getLootTable(key);
            final LootParams params = new LootParams.Builder(server)
                .withParameter(LootContextParams.THIS_ENTITY, player)
                .withParameter(LootContextParams.ORIGIN, player.position())
                .withParameter(LootContextParams.TOOL, stack)
                .create(LootContextParamSets.FISHING);
            table.getRandomItems(params,
                result -> player.getInventory().placeItemBackInInventory(result, Prediction.SERVER_ONLY));
            player.awardStat(Stats.ITEM_USED.get(this));
            return new ItemStack(LFC.item("pan/empty"));
        }
        return stack;
    }
}

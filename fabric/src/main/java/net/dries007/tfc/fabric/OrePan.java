/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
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
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.component.ItemLore;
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
    private static final Map<Block, Identifier> MODELS = new HashMap<>();
    private static final Map<Identifier, Identifier> DEPOSITS = new HashMap<>();

    static void register()
    {
        Registry.register(BuiltInRegistries.SOUND_EVENT, PANNING.location(), PANNING);
        for (String ore : Ores.DEPOSITS)
        {
            for (String rock : Stone.ROCKS)
            {
                final Block deposit = LFC.block("deposit/" + ore + "/" + rock, p -> new Block(p.mapColor(MapColor.STONE).sound(BlockSoundSets.GRAVEL).strength(Stone.hardness(rock, 2f))));
                final Identifier model = LFC.id("pan/" + ore + "/" + rock);
                MODELS.put(deposit, model);
                DEPOSITS.put(model, LFC.id(ore + "/" + rock));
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
            final Block deposit = level.getBlockState(pos).getBlock();
            final Identifier model = MODELS.get(deposit);
            if (player == null || model == null || !level.mayInteract(player, pos)) return InteractionResult.PASS;
            final Deposit definition = Deposit.MANAGER.get(DEPOSITS.get(model));
            if (definition == null || !definition.matches(new ItemStack(deposit))) return InteractionResult.PASS;
            if (level instanceof ServerLevel && level.destroyBlock(pos, false, player))
            {
                final ItemStack filled = new ItemStack(LFC.item("pan/filled"));
                filled.set(DataComponents.ITEM_MODEL, model);
                filled.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("tfc.tooltip.pan.contents").append(deposit.getName()))));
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
        if (hand != InteractionHand.MAIN_HAND || !DEPOSITS.containsKey(player.getItemInHand(hand).get(DataComponents.ITEM_MODEL))) return InteractionResult.PASS;
        if (level.isWaterAt(player.blockPosition())) return ItemUtils.startUsingInstantly(level, player, hand);
        if (level instanceof ServerLevel) player.sendOverlayMessage(Component.translatable("tfc.tooltip.pan.water"));
        return InteractionResult.PASS;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity)
    {
        return 120;
    }

    @Override
    public ItemUseAnimation getUseAnimation(ItemStack stack)
    {
        return ItemUseAnimation.BRUSH;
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
        final Identifier id = DEPOSITS.get(stack.get(DataComponents.ITEM_MODEL));
        final Deposit definition = id == null ? null : Deposit.MANAGER.get(id);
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

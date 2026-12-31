/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.BlockTransformers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class KnappingTools
{
    private static final TagKey<Block> HAMMER = TagKey.create(Registries.BLOCK, LFC.id("mineable/hammer"));
    private static final TagKey<Block> HOE = TagKey.create(Registries.BLOCK, LFC.id("mineable/hoe"));
    private static final TagKey<Block> CONSUMES_DURABILITY = TagKey.create(Registries.BLOCK, LFC.id("consumes_tool_durability"));
    private static final TagKey<Block> KNIFE = TagKey.create(Registries.BLOCK, LFC.id("mineable/knife"));
    private static final TagKey<Item> REPAIR = TagKey.create(Registries.ITEM, LFC.id("stone_tool_repair_materials"));

    static void register()
    {
        registerSet("igneous_intrusive", 60, 4.7f, 2f, 5);
        registerSet("igneous_extrusive", 70, 4.7f, 2f, 5);
        registerSet("sedimentary", 50, 4f, 2f, 5);
        registerSet("metamorphic", 55, 4.35f, 2f, 5);
        registerSet("obsidian", 60, 5f, 2.5f, 8);
    }

    private static void registerSet(String category, int durability, float speed, float damage, int enchantability)
    {
        final ToolMaterial tier = new ToolMaterial(BlockTags.INCORRECT_FOR_WOODEN_TOOL, durability, speed, damage, enchantability, REPAIR);
        final boolean obsidian = category.equals("obsidian");
        final String prefix = obsidian ? "obsidian_" : "stone/";
        final String suffix = obsidian ? "" : "/" + category;
        final ItemLore lore = new ItemLore(List.of(Component.translatable("tfc.enum.rockcategory." + category).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC)));
        for (String tool : List.of("axe", "hammer", "hoe", "javelin", "knife", "shovel"))
        {
            LFC.item(prefix + tool + "_head" + suffix, p -> new Item(obsidian ? p : p.component(DataComponents.LORE, lore)));
        }

        // Vanilla adds the material bonus. TFC instead multiplies that bonus by a tool-specific factor.
        LFC.item(prefix + "axe" + suffix, p -> new Item(p.axe(tier, 1.5f * damage - damage, -3.2f)));
        LFC.item(prefix + "hammer" + suffix, p -> new Digger(p.tool(tier, HAMMER, 0f, -3f, 0f)));
        LFC.item(prefix + "hoe" + suffix, p -> new Digger(p.tool(tier, HOE, 0.5f * damage - damage, -3f, 0f)
            .delayedHolderComponent(DataComponents.BLOCK_TRANSFORMER, BlockTransformers.HOE)));
        LFC.item(prefix + "javelin" + suffix, p -> new Javelin(p.sword(tier, 0.7f * damage - damage, -2.2f), 1.5f * damage));
        LFC.item(prefix + "knife" + suffix, p -> new Digger(p.tool(tier, KNIFE, 0.6f * damage - damage, -2f, 0f)));
        LFC.item(prefix + "shovel" + suffix, p -> new Item(p.shovel(tier, 0.875f * damage - damage, -3f)));
        if (obsidian)
        {
            LFC.item("obsidian_macuahuitl", p -> new Item(p.sword(tier, 0f, -2.4f)));
        }
    }

    public static float thrownDamage(ItemStack weapon, float vanilla)
    {
        return weapon.getItem() instanceof Javelin javelin ? javelin.damage : vanilla;
    }

    static final class Digger extends Item
    {
        Digger(Properties properties)
        {
            super(properties);
        }

        @Override
        public boolean mineBlock(ItemStack stack, Level level, BlockState state, BlockPos pos, LivingEntity entity)
        {
            if (!level.isClientSide() && (state.is(CONSUMES_DURABILITY) || state.getDestroySpeed(level, pos) != 0f))
            {
                stack.hurtAndBreak(1, entity, EquipmentSlot.MAINHAND);
            }
            return true;
        }
    }

    static final class Javelin extends Item
    {
        private final float damage;

        Javelin(Properties properties, float damage)
        {
            super(properties.component(DataComponents.LORE, new ItemLore(List.of(
                Component.translatable("tfc.tooltip.javelin.thrown_damage", String.format(Locale.ROOT, "%.0f", damage)).withStyle(ChatFormatting.DARK_GREEN)))));
            this.damage = damage;
        }
        @Override public net.minecraft.world.item.ItemUseAnimation getUseAnimation(ItemStack stack) { return net.minecraft.world.item.ItemUseAnimation.SPEAR; }
        @Override public int getUseDuration(ItemStack stack, LivingEntity entity) { return 72000; }
        @Override public net.minecraft.world.InteractionResult use(Level level, net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand)
        {
            if (player.getItemInHand(hand).nextDamageWillBreak()) return net.minecraft.world.InteractionResult.FAIL;
            player.startUsingItem(hand); return net.minecraft.world.InteractionResult.CONSUME;
        }
        @Override public boolean releaseUsing(ItemStack stack, Level level, LivingEntity entity, int remaining)
        {
            if (!(entity instanceof net.minecraft.world.entity.player.Player player) || getUseDuration(stack,entity)-remaining<10) return false;
            if (level instanceof net.minecraft.server.level.ServerLevel server)
            {
                stack.hurtAndBreak(1,player,player.getUsedItemHand());
                if (stack.isEmpty()) return false;
                ThrownJavelin projectile=new ThrownJavelin(server,player,stack);
                projectile.shootFromRotation(player,player.getXRot(),player.getYRot(),0f,2.5f,1f);
                if (player.getAbilities().instabuild) projectile.pickup=net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup.CREATIVE_ONLY;
                server.addFreshEntity(projectile);
                server.playSound(null,projectile,TFCSounds.JAVELIN_THROWN.get(),net.minecraft.sounds.SoundSource.PLAYERS,1f,1f);
                if (!player.getAbilities().instabuild) player.getInventory().removeItem(stack);
                player.awardStat(net.minecraft.stats.Stats.ITEM_USED.get(this));
            }
            return true;
        }
    }
}

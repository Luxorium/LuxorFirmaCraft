/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import java.util.List;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.BlockTransformers;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

final class OreTools
{
    private static final TagKey<Item> REPAIR = TagKey.create(Registries.ITEM, LFC.id("metal_tool_repair_materials"));
    private static final TagKey<Block> SCYTHE = mineable("scythe");
    private static final TagKey<Block> CONSUMES_DURABILITY = TagKey.create(Registries.BLOCK, LFC.id("consumes_tool_durability"));

    private static TagKey<Block> mineable(String name)
    {
        return TagKey.create(Registries.BLOCK, LFC.id("mineable/" + name));
    }

    static void register()
    {
        OreToolRecipe.register();
        PayloadTypeRegistry.clientboundPlay().register(OreProspecting.Sample.TYPE, OreProspecting.Sample.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OreProspecting.Result.TYPE, OreProspecting.Result.CODEC);
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
            if (player instanceof ServerPlayer server && player.isCreative() && player.getMainHandItem().getItem() instanceof Scythe)
            {
                harvest(level, server, player.getMainHandItem(), pos, state);
            }
        });
        register("copper", 1, 600, 5.25f, 3.25f, 8);
        register("bronze", 2, 1300, 7.3f, 4f, 13);
        register("bismuth_bronze", 2, 1200, 6.65f, 4f, 10);
        register("black_bronze", 2, 1460, 6f, 4.25f, 10);
        register("wrought_iron", 3, 2200, 8f, 4.75f, 12);
        register("steel", 4, 3300, 9.5f, 5.75f, 12);
        register("black_steel", 5, 4200, 11f, 7f, 17);
        register("blue_steel", 6, 6500, 12f, 9f, 22);
        register("red_steel", 6, 6500, 12f, 9f, 22);
    }

    private static void register(String metal, int level, int durability, float speed, float damage, int enchantability)
    {
        final TagKey<Block> incorrect = switch (level)
        {
            case 1 -> BlockTags.INCORRECT_FOR_STONE_TOOL;
            case 2, 3 -> BlockTags.INCORRECT_FOR_IRON_TOOL;
            case 4 -> BlockTags.INCORRECT_FOR_DIAMOND_TOOL;
            default -> BlockTags.INCORRECT_FOR_NETHERITE_TOOL;
        };
        final ToolMaterial tier = new ToolMaterial(incorrect, durability, speed, damage, enchantability, REPAIR);
        final Rarity rarity = switch (level)
        {
            case 6 -> Rarity.EPIC;
            case 5 -> Rarity.RARE;
            case 4 -> Rarity.UNCOMMON;
            default -> Rarity.COMMON;
        };
        for (String head : List.of("pickaxe_head", "propick_head", "axe_head", "shovel_head", "hoe_head", "chisel_head", "hammer_head", "saw_blade", "javelin_head", "sword_blade", "mace_head", "knife_blade", "scythe_blade"))
        {
            LFC.item("metal/" + head + "/" + metal, p -> new Item(p.rarity(rarity)));
        }

        LFC.item("metal/pickaxe/" + metal, p -> new Item(p.rarity(rarity).pickaxe(tier, 0.75f * damage - damage, -2.8f)));
        LFC.item("metal/propick/" + metal, p -> new OreProspecting(p.rarity(rarity).tool(tier, mineable("propick"), -0.5f * damage, -2.8f, 0f), level));
        LFC.item("metal/axe/" + metal, p -> new Item(p.rarity(rarity).axe(tier, 1.5f * damage - damage, -3.1f)));
        LFC.item("metal/shovel/" + metal, p -> new Item(p.rarity(rarity).shovel(tier, 0.875f * damage - damage, -3f)));
        LFC.item("metal/hoe/" + metal, p -> new KnappingTools.Digger(p.rarity(rarity).tool(tier, mineable("hoe"), -0.5f * damage, -2f, 0f)
            .delayedHolderComponent(DataComponents.BLOCK_TRANSFORMER, BlockTransformers.HOE)));
        LFC.item("metal/chisel/" + metal, p -> new OreChisel(p.rarity(rarity).tool(tier, mineable("chisel"), 0.27f * damage - damage, 1.5f, 0f)));
        LFC.item("metal/hammer/" + metal, p -> new KnappingTools.Digger(p.rarity(rarity).tool(tier, mineable("hammer"), 0f, -3f, 0f)));
        LFC.item("metal/saw/" + metal, p -> new Item(p.rarity(rarity).axe(tier, -0.5f * damage, -3f)));
        LFC.item("metal/javelin/" + metal, p -> new KnappingTools.Javelin(p.rarity(rarity).sword(tier, 0.7f * damage - damage, -2.6f), 1.5f * damage));
        LFC.item("metal/sword/" + metal, p -> new Item(p.rarity(rarity).sword(tier, 0f, -2.4f)));
        LFC.item("metal/mace/" + metal, p -> new Mace(p.rarity(rarity).durability(durability).enchantable(15), 1.3f * damage));
        LFC.item("metal/knife/" + metal, p -> new KnappingTools.Digger(p.rarity(rarity).tool(tier, mineable("knife"), 0.6f * damage - damage, -2f, 0f)));
        LFC.item("metal/scythe/" + metal, p -> new Scythe(p.rarity(rarity).tool(tier, SCYTHE, 0.7f * damage - damage, -3.2f, 0f)));
    }

    private static final class Mace extends MaceItem
    {
        Mace(Properties properties, float damage)
        {
            super(properties.component(DataComponents.WEAPON, new Weapon(1)).attributes(ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, damage, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, -3.4f, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build()));
        }

        @Override
        public float getAttackDamageBonus(Entity target, float damage, DamageSource source)
        {
            return 0f;
        }
    }

    static boolean isScythe(ItemStack stack) { return stack.getItem() instanceof Scythe; }

    private static final class Scythe extends Item
    {
        Scythe(Properties properties)
        {
            super(properties);
        }

        @Override
        public boolean mineBlock(ItemStack stack, Level level, BlockState state, BlockPos origin, LivingEntity entity)
        {
            if (entity instanceof ServerPlayer player)
            {
                harvest(level, player, stack, origin, state);
                if (state.is(CONSUMES_DURABILITY) || state.getDestroySpeed(level, origin) != 0f)
                {
                    stack.hurtAndBreak(1, entity, EquipmentSlot.MAINHAND);
                }
            }
            return true;
        }
    }

    private static void harvest(Level level, ServerPlayer player, ItemStack stack, BlockPos origin, BlockState state)
    {
        final boolean lowerPlant = state.getValueOrElse(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER) == DoubleBlockHalf.LOWER
            || state.getValueOrElse(WildPlant.TallGrass.PART, DoubleBlockHalf.UPPER) == DoubleBlockHalf.LOWER
            || state.getValueOrElse(WildPlant.TallCrop.PART, WildCropSeason.Part.TOP) == WildCropSeason.Part.BOTTOM
            || state.getValueOrElse(CropState.PART, WildCropSeason.Part.TOP) == WildCropSeason.Part.BOTTOM;
        final BlockPos skip = lowerPlant ? origin.above() : origin;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-1, -1, -1), origin.offset(1, 1, 1)))
        {
            if (pos.equals(origin) || pos.equals(skip) || !level.isLoaded(pos)) continue;
            BlockPos target = pos.immutable();
            BlockState neighbor = level.getBlockState(target);
            if (!neighbor.is(SCYTHE) || !stack.isCorrectToolForDrops(neighbor) || !level.mayInteract(player, target)) continue;
            if (neighbor.getDestroySpeed(level, target) < 0f) continue;
            // The original scythe specially harvests the lower half of tall grass
            // when only its upper half is inside the 3x3x3 sweep.
            if (neighbor.getBlock() instanceof WildPlant.TallGrass
                && neighbor.getValue(WildPlant.TallGrass.PART) == DoubleBlockHalf.UPPER)
            {
                final BlockPos below = target.below();
                final BlockState lower = level.getBlockState(below);
                if (lower.is(neighbor.getBlock()) && lower.getValue(WildPlant.TallGrass.PART) == DoubleBlockHalf.LOWER)
                {
                    if (below.equals(origin) || !level.mayInteract(player, below)) continue;
                    if (!player.isCreative()) Block.dropResources(lower, level, below, null, player, player.getMainHandItem());
                    level.setBlock(below, lower.getFluidState().createLegacyBlock(),
                        Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_KNOWN_SHAPE);
                    level.levelEvent(null, net.minecraft.world.level.block.LevelEvent.PARTICLES_DESTROY_BLOCK, below, Block.getId(lower));
                }
            }
            else if (!player.isCreative())
            {
                final var blockEntity = neighbor.hasBlockEntity() ? level.getBlockEntity(target) : null;
                // Capture crop yield from the live block entity, before destroyBlock clears it.
                Block.dropResources(neighbor, level, target, blockEntity, player, player.getMainHandItem());
            }
            level.destroyBlock(target, false, player);
        }
    }
}

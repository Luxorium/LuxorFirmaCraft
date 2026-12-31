/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.dispenser.DispenseBehaviorIds;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.component.BlocksAttacks;

/** Additional upstream metal parts and tools, independent of the metal registry. */
final class MetalUtilityPort
{
    static void register()
    {
        weakenVanillaShield();
        register("copper", 600, 3.25f, 8, Rarity.COMMON);
        register("bronze", 1300, 4f, 13, Rarity.COMMON);
        register("bismuth_bronze", 1200, 4f, 10, Rarity.COMMON);
        register("black_bronze", 1460, 4.25f, 10, Rarity.COMMON);
        register("wrought_iron", 2200, 4.75f, 12, Rarity.COMMON);
        register("steel", 3300, 5.75f, 12, Rarity.UNCOMMON);
        register("black_steel", 4200, 7f, 17, Rarity.RARE);
        register("blue_steel", 6500, 9f, 22, Rarity.EPIC);
        register("red_steel", 6500, 9f, 22, Rarity.EPIC);
    }

    private static void register(String metal, int uses, float attack, int enchantment, Rarity rarity)
    {
        LFC.item("metal/fish_hook/" + metal, p -> new Item(p.rarity(rarity)));
        LFC.item("metal/tuyere/" + metal, p -> new Item(p.rarity(rarity).durability(uses).enchantable(enchantment)));
        LFC.item("metal/fishing_rod/" + metal, p -> new FishingRod(p.rarity(rarity).durability(uses).enchantable(1), metal));
        LFC.item("metal/shears/" + metal, p -> new ShearsItem(p.rarity(rarity).durability(uses)
            .delayedComponent(DataComponents.TOOL, ShearsItem::createToolProperties).dispensed(DispenseBehaviorIds.SHEARS)));
        // Upstream blocks a tier-dependent fraction of melee damage, but all
        // blockable projectile damage. The two reductions are additive.
        final float blocked = 0.25f + 0.75f * Math.clamp(attack / 12f, 0f, 1f);
        LFC.item("metal/shield/" + metal, p -> new ShieldItem(p.rarity(rarity).durability(uses).enchantable(enchantment)
            .equippableUnswappable(EquipmentSlot.OFFHAND).dispensed(DispenseBehaviorIds.EQUIPMENT)
            .component(DataComponents.BREAK_SOUND, SoundEvents.SHIELD_BREAK)
            .delayedComponent(DataComponents.BLOCKS_ATTACKS, lookup -> new BlocksAttacks(0.25f, 1f, List.of(
                new BlocksAttacks.DamageReduction(90f, Optional.empty(), 0f, blocked),
                new BlocksAttacks.DamageReduction(90f, Optional.of(lookup.getOrThrow(DamageTypeTags.IS_PROJECTILE)), 0f, 1f - blocked)),
                new BlocksAttacks.ItemDamageFunction(3f, 1f, 1f), Optional.of(lookup.getOrThrow(DamageTypeTags.BYPASSES_SHIELD)),
                Optional.of(SoundEvents.SHIELD_BLOCK), Optional.of(SoundEvents.SHIELD_BREAK)))));
    }

    /** The plain shield stops all projectiles, and only a quarter of any other blow. */
    static void weakenVanillaShield()
    {
        net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents.MODIFY.register(context -> context.modify(net.minecraft.world.item.Items.SHIELD, (builder, lookup, item) ->
            builder.set(DataComponents.BLOCKS_ATTACKS, new BlocksAttacks(0.25f, 1f, List.of(
                new BlocksAttacks.DamageReduction(90f, Optional.empty(), 0f, 0.25f),
                new BlocksAttacks.DamageReduction(90f, Optional.of(lookup.lookupOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getOrThrow(DamageTypeTags.IS_PROJECTILE)), 0f, 0.75f)),
                new BlocksAttacks.ItemDamageFunction(3f, 1f, 1f), Optional.of(lookup.lookupOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getOrThrow(DamageTypeTags.BYPASSES_SHIELD)),
                Optional.of(SoundEvents.SHIELD_BLOCK), Optional.of(SoundEvents.SHIELD_BREAK)))));
    }
}

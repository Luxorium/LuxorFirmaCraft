/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Locale;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.dries007.tfc.fabric.util.PhysicalDamage;
import net.dries007.tfc.fabric.util.data.EntityDamageResistance;
import net.dries007.tfc.fabric.util.data.ItemDamageResistance;

public final class PhysicalResistance
{
    private enum Type { PIERCING, CRUSHING, SLASHING }
    private static final Type[] ITEM_PRIORITY = {Type.PIERCING, Type.SLASHING, Type.CRUSHING};
    private static final TagKey<DamageType> BYPASS = TagKey.create(Registries.DAMAGE_TYPE, LFC.id("bypasses_damage_resistances"));

    private static Type damageType(DamageSource source)
    {
        if (source.is(BYPASS)) return null;
        for (Type type : Type.values())
        {
            if (source.is(TagKey.create(Registries.DAMAGE_TYPE, LFC.id("is_" + type.name().toLowerCase(Locale.ROOT))))) return type;
        }
        // A projectile carries its firing weapon even after the shooter switches hands.
        if (source.getDirectEntity() != source.getEntity())
        {
            final ItemStack weapon = source.getWeaponItem();
            final Type projectileType = weapon == null ? null : itemType(weapon);
            if (projectileType != null) return projectileType;
            final Type directType = entityType(source.getDirectEntity());
            if (directType != null) return directType;
        }
        final Entity attacker = source.getEntity();
        if (attacker instanceof LivingEntity living)
        {
            final Type weapon = itemType(living.getMainHandItem());
            if (weapon != null) return weapon;
        }
        return entityType(attacker);
    }

    private static Type entityType(Entity entity)
    {
        if (entity != null)
        {
            for (Type type : ITEM_PRIORITY)
            {
                final TagKey<EntityType<?>> tag = TagKey.create(Registries.ENTITY_TYPE, LFC.id("deals_" + type.name().toLowerCase(Locale.ROOT) + "_damage"));
                if (entity.getType().builtInRegistryHolder().is(tag)) return type;
            }
        }
        return null;
    }

    private static Type itemType(ItemStack stack)
    {
        for (Type type : ITEM_PRIORITY)
        {
            final TagKey<Item> tag = TagKey.create(Registries.ITEM, LFC.id("deals_" + type.name().toLowerCase(Locale.ROOT) + "_damage"));
            if (stack.is(tag)) return type;
        }
        return null;
    }

    private static float value(PhysicalDamage damage, Type type)
    {
        if (type == null) return Math.max(damage.piercing(), Math.max(damage.slashing(), damage.crushing()));
        return switch (type)
        {
            case PIERCING -> damage.piercing();
            case SLASHING -> damage.slashing();
            case CRUSHING -> damage.crushing();
        };
    }

    public static float apply(LivingEntity target, DamageSource source, float amount)
    {
        if (amount == Float.MAX_VALUE) return amount;
        final Type type = damageType(source);
        float resistance = 0;
        final EntityDamageResistance natural = type == null ? null : naturalResistance(target);
        if (natural != null) resistance += value(natural.damages(), type);
        for (EquipmentSlot slot : EquipmentSlot.VALUES)
        {
            if (!slot.isArmor()) continue;
            final ItemDamageResistance armor = ItemDamageResistance.get(target.getItemBySlot(slot));
            if (armor != null) resistance += value(armor.damages(), type);
        }
        return amount * (float) Math.exp(-0.01 * resistance);
    }

    private static EntityDamageResistance naturalResistance(Entity target)
    {
        // Upstream uses a bare entity tag ID. Also accept a bare entity type ID,
        // so datapacks can supply a resistance for a single entity directly.
        final var holder = target.getType().builtInRegistryHolder();
        final var typeId = BuiltInRegistries.ENTITY_TYPE.getKey(target.getType());
        for (EntityDamageResistance resistance : EntityDamageResistance.MANAGER.getValues())
        {
            if (holder.is(resistance.entity()) || resistance.entity().location().equals(typeId)) return resistance;
        }
        return null;
    }

    static void addTooltip(ItemStack stack, List<Component> tooltip)
    {
        final Type type = itemType(stack);
        if (type != null) tooltip.add(Component.translatable("tfc.tooltip.deals_damage." + type.name().toLowerCase(Locale.ROOT)));
        final ItemDamageResistance item = ItemDamageResistance.get(stack);
        if (item != null)
        {
            final PhysicalDamage d = item.damages();
            tooltip.add(Component.translatable("tfc.tooltip.resists_damage", percentage(d.slashing()), percentage(d.piercing()), percentage(d.crushing())));
        }
    }

    private static Component percentage(float resistance)
    {
        final double fraction = 1 - Math.exp(-0.01 * resistance);
        return fraction >= 0.999999 ? Component.translatable("tfc.tooltip.immune_to_damage") : Component.literal(String.format(Locale.ROOT, "%.0f%%", fraction * 100));
    }
}

/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;

final class ArmorPort
{
    private static final TagKey<Item> REPAIR = TagKey.create(Registries.ITEM, LFC.id("metal_armor_repair_materials"));

    static void register()
    {
        register("copper", 160, 200, 215, 150, 1, 3, 4, 1, 9, 0, 0, Rarity.COMMON);
        register("bismuth_bronze", 250, 288, 311, 240, 1, 4, 4, 1, 9, 0, 0, Rarity.COMMON);
        register("black_bronze", 285, 340, 336, 262, 1, 4, 4, 1, 9, 0, 0, Rarity.COMMON);
        register("bronze", 270, 315, 323, 251, 1, 4, 4, 1, 9, 0, 0, Rarity.COMMON);
        register("wrought_iron", 429, 495, 528, 370, 1, 4, 5, 2, 12, 0, 0, Rarity.COMMON);
        register("steel", 520, 600, 640, 440, 2, 5, 6, 2, 12, 1, 0, Rarity.UNCOMMON);
        register("black_steel", 650, 750, 800, 550, 2, 5, 6, 2, 17, 2, 0.05f, Rarity.RARE);
        register("blue_steel", 860, 960, 1088, 748, 3, 6, 8, 3, 23, 3, 0.1f, Rarity.EPIC);
        register("red_steel", 884, 1020, 1010, 715, 3, 6, 8, 3, 23, 3, 0.1f, Rarity.EPIC);
    }

    private static void register(String metal, int feetDurability, int legsDurability, int chestDurability, int headDurability,
        int feet, int legs, int chest, int head, int enchantment, float toughness, float knockback, Rarity rarity)
    {
        final ArmorMaterial material = new ArmorMaterial(1, Map.of(
            ArmorType.BOOTS, feet, ArmorType.LEGGINGS, legs, ArmorType.CHESTPLATE, chest,
            ArmorType.HELMET, head, ArmorType.BODY, chest), enchantment, TFCSounds.armor(metal),
            toughness, knockback, REPAIR, ResourceKey.create(EquipmentAssets.ROOT_ID, LFC.id(metal)));
        armor(metal, "helmet", ArmorType.HELMET, headDurability, rarity, material);
        armor(metal, "chestplate", ArmorType.CHESTPLATE, chestDurability, rarity, material);
        armor(metal, "greaves", ArmorType.LEGGINGS, legsDurability, rarity, material);
        armor(metal, "boots", ArmorType.BOOTS, feetDurability, rarity, material);
        for (String name : new String[] {"helmet", "chestplate", "greaves", "boots"})
        {
            LFC.item("metal/unfinished_" + name + "/" + metal, p -> new Item(p.rarity(rarity)));
        }
        LFC.item("metal/horse_armor/" + metal, p -> new Item(p.rarity(rarity).horseArmor(material).durability(chestDurability).enchantable(enchantment)));
    }

    private static void armor(String metal, String name, ArmorType slot, int durability, Rarity rarity, ArmorMaterial material)
    {
        LFC.item("metal/" + name + "/" + metal, p -> new Item(p.rarity(rarity).humanoidArmor(material, slot).durability(durability)));
    }
}

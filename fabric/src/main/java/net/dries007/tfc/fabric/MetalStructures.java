/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Set;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.properties.BlockSetType;

final class MetalStructures
{
    private static final List<String> METALS = List.of("copper", "bronze", "bismuth_bronze", "black_bronze", "wrought_iron", "steel", "black_steel", "blue_steel", "red_steel");
    private static final Set<String> WEATHERING = Set.of("copper", "bronze", "wrought_iron", "steel");
    private static final String[] GRATES = {"grate", "exposed_grate", "weathered_grate", "oxidized_grate"};

    static void register()
    {
        LFC.item("lamp_glass", Item::new);
        for (String metal : METALS)
        {
            final Rarity rarity = switch (metal)
            {
                case "steel" -> Rarity.UNCOMMON;
                case "black_steel" -> Rarity.RARE;
                case "blue_steel", "red_steel" -> Rarity.EPIC;
                default -> Rarity.COMMON;
            };
            LFC.item("metal/unfinished_lamp/" + metal, p -> new Item(p.rarity(rarity)));
            final var color = MetalBlocks.color(metal);
            final float resistance = MetalBlocks.resistance(metal);
            LFC.block("metal/bars/" + metal, p -> new IronBarsBlock(p.mapColor(color).requiresCorrectToolForDrops().strength(6, 7).sound(BlockSoundSets.METAL).noOcclusion()) {});
            LFC.block("metal/trapdoor/" + metal, p -> new TrapDoorBlock(BlockSetType.IRON, p.mapColor(color).requiresCorrectToolForDrops().strength(5).sound(BlockSoundSets.METAL).noOcclusion().isValidSpawn((state, level, pos, entity) -> false)) {});
            final boolean weathering = WEATHERING.contains(metal);
            Block previous = null;
            for (int age = 0; age < (weathering ? GRATES.length : 1); age++)
            {
                final boolean ages = weathering && age < GRATES.length - 1;
                final Block grate = LFC.block("metal/" + GRATES[age] + "/" + metal, p -> new MetalGrate(p, color, ages, resistance));
                if (weathering) MetalBlocks.track(grate, age, previous);
                previous = grate;
            }
        }
        MetalLamp.register(METALS);
    }
}

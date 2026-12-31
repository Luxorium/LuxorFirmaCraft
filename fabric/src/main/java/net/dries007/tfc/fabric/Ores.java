/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.List;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

final class Ores
{
    static final List<String> GRADED = List.of("native_copper", "native_gold", "hematite", "native_silver", "cassiterite", "bismuthinite", "garnierite", "malachite", "magnetite", "limonite", "sphalerite", "tetrahedrite");
    static final List<String> UNGRADED = List.of("gypsum", "cinnabar", "cryolite", "borax", "graphite", "saltpeter", "sulfur", "sylvite", "amethyst", "diamond", "emerald", "lapis_lazuli", "opal", "pyrite", "ruby", "sapphire", "topaz");
    static final List<String> DEPOSITS = List.of("native_copper", "native_silver", "native_gold", "cassiterite");

    static void register()
    {
        for (String ore : GRADED)
        {
            loose("ore/small_" + ore);
            for (String grade : List.of("poor", "normal", "rich"))
            {
                mineral(grade + "_" + ore);
            }
        }
        UNGRADED.forEach(Ores::mineral);

        for (String event : List.of("break", "fall", "hit", "place", "step"))
        {
            final Identifier id = LFC.id("block.charcoal." + event);
            Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
        }
        for (String coal : List.of("bituminous_coal", "lignite"))
        {
            final Block block = LFC.block(coal, p -> new Block(p.mapColor(MapColor.TERRACOTTA_BLACK).strength(6f).sound(ResourceKey.create(Registries.BLOCK_SOUND_SET, LFC.id("charcoal"))).requiresCorrectToolForDrops()));
            FlammableBlockRegistry.getDefaultInstance().add(block, 120, 5);
            LFC.item("ore/" + coal, Item::new);
        }
        LFC.block("halite", p -> new Block(p.mapColor(MapColor.SNOW).strength(6f).sound(BlockSoundSets.STONE).requiresCorrectToolForDrops()));
        LFC.item("ore/halite", Item::new);
        LFC.item("powder/salt", Item::new);

        loose("groundcover/pumice");
        loose("groundcover/obsidian_shard");
        OrePan.register();
        OreProspecting.register();
        OreTools.register();
    }

    private static void mineral(String name)
    {
        LFC.item("ore/" + name, Item::new);
        for (String rock : Stone.ROCKS)
        {
            LFC.block("ore/" + name + "/" + rock, p -> new Block(p.mapColor(MapColor.STONE).strength(Stone.hardness(rock, 6.5f), 10f).sound(BlockSoundSets.STONE).requiresCorrectToolForDrops()));
        }
    }

    private static void loose(String path)
    {
        final boolean ore = path.startsWith("ore/");
        LFC.block(path, p -> new OrePieceBlock(p.mapColor(ore ? MapColor.GRASS : MapColor.PLANT)
            .sound(ore ? BlockSoundSets.NETHER_ORE : BlockSoundSets.NETHER_WART)
            .strength(0.05f, 0f).noCollision().noOcclusion().pushReaction(PushReaction.POPPED)));
    }
}

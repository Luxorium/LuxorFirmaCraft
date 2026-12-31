/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.MudBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;

final class Soils
{
    static final List<String> VARIANTS = List.of("entisol", "aridisol", "oxisol", "fluvisol", "andisol", "podzol", "alfisol", "mollisol");
    private static final Map<Block, Block> GRASS = new IdentityHashMap<>();

    static void register()
    {
        final java.util.List<Block> farmland = new java.util.ArrayList<>();
        for (String variant : VARIANTS)
        {
            LFC.block("coarse_dirt/" + variant, p -> new Block(p.mapColor(MapColor.DIRT).sound(BlockSoundSets.GRAVEL)
                .strength(1.6f).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops()));
            LFC.block("mud/" + variant, p -> new MudBlock(p.mapColor(MapColor.DIRT).sound(BlockSoundSets.MUD)
                .strength(2f).speedFactor(0.8f).isRedstoneConductor((state, level, pos) -> true)
                .isViewBlocking((state, level, pos, bounds) -> true).isSuffocating((state, level, pos) -> true)
                .instrument(NoteBlockInstrument.BASEDRUM)));
            final Block dirt = LFC.block("dirt/" + variant, p -> new SoilDirt(p.mapColor(MapColor.DIRT).strength(1.4f).sound(BlockSoundSets.GRAVEL), variant));
            farmland.add(LFC.block("farmland/" + variant, p -> new SoilFarmland(p.mapColor(MapColor.DIRT).strength(1.3f).sound(BlockSoundSets.GRAVEL).randomTicks().isSuffocating((state, level, pos) -> true).isViewBlocking((state, level, pos, bounds) -> true), dirt)));
            final Block clay = LFC.block("clay/" + variant, p -> new SoilDirt(p.mapColor(MapColor.DIRT).strength(1.5f).sound(BlockSoundSets.GRAVEL), variant));
            final Block grass = LFC.block("grass/" + variant, p -> new SoilGrass(p.mapColor(MapColor.GRASS).strength(1.8f).sound(BlockSoundSets.GRASS).randomTicks(), dirt, false, variant));
            final Block clayGrass = LFC.block("clay_grass/" + variant, p -> new SoilGrass(p.mapColor(MapColor.GRASS).strength(1.8f).sound(BlockSoundSets.GRASS).randomTicks(), clay, false, variant));
            LFC.block("clay_duff/" + variant, p -> new SoilGrass(p.mapColor(MapColor.GRASS).strength(1.8f).sound(BlockSoundSets.GRASS).randomTicks(), clay, true, variant));
            LFC.block("grass_path/" + variant, p -> new SoilPath(p.mapColor(MapColor.DIRT).strength(1.5f).sound(BlockSoundSets.GRASS), dirt));
            LFC.block("duff/" + variant, p -> new SoilGrass(p.mapColor(MapColor.GRASS).strength(1.6f).sound(BlockSoundSets.GRASS).randomTicks(), dirt, true, variant));
            GRASS.put(dirt, grass);
            GRASS.put(clay, clayGrass);
        }
        SoilFarmlandData.register(farmland.toArray(Block[]::new));
        LFC.block("kaolin_clay_grass", p -> new SoilGrass(p.mapColor(MapColor.GRASS).strength(5f).sound(BlockSoundSets.GRAVEL).randomTicks(), () -> LFC.block("red_kaolin_clay"), false, null));
        LFC.block("hardened_clay", p -> new Block(p.mapColor(MapColor.TERRACOTTA_ORANGE).strength(7.0f)
            .sound(BlockSoundSets.PACKED_MUD).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops()));
        SoilLandslides.register();
        sand("brown", MapColor.DIRT);
        sand("white", MapColor.QUARTZ);
        sand("black", MapColor.TERRACOTTA_BLACK);
        sand("red", MapColor.TERRACOTTA_RED);
        sand("yellow", MapColor.SAND);
        sand("green", MapColor.COLOR_GREEN);
        sand("pink", MapColor.TERRACOTTA_PINK);
    }

    private static void sand(String color, MapColor mapColor)
    {
        LFC.block("sand/" + color, p -> new StoneSlide(p.mapColor(mapColor).strength(0.5f).sound(BlockSoundSets.SAND)));
        final String path = "raw_sandstone/" + color;
        final Block sandstone = LFC.block(path, p -> new Block(p.mapColor(mapColor).strength(0.8f).requiresCorrectToolForDrops()));
        LFC.block(path + "_slab", p -> new SlabBlock(p.mapColor(mapColor).strength(0.8f).requiresCorrectToolForDrops()));
        LFC.block(path + "_stairs", p -> new StairBlock(sandstone.defaultBlockState(), p.mapColor(mapColor).strength(0.8f).requiresCorrectToolForDrops()));
        LFC.block(path + "_wall", p -> new WallBlock(p.mapColor(mapColor).strength(0.8f).requiresCorrectToolForDrops()));
    }

    static Block grassFor(Block dirt)
    {
        return GRASS.get(dirt);
    }
}

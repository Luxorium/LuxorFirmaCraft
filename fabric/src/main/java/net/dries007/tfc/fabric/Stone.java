/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.MagmaBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;

enum Stone
{
    GRANITE(MapColor.RAW_IRON, 0.2f),
    DIORITE(MapColor.METAL, 0.2f),
    GABBRO(MapColor.COLOR_GRAY, 0.2f),
    SHALE(MapColor.COLOR_GRAY, -0.4f),
    CLAYSTONE(MapColor.TERRACOTTA_YELLOW, -0.4f),
    LIMESTONE(MapColor.TERRACOTTA_WHITE, -0.4f),
    CONGLOMERATE(MapColor.TERRACOTTA_LIGHT_GRAY, -0.4f),
    DOLOMITE(MapColor.COLOR_GRAY, -0.4f),
    CHERT(MapColor.TERRACOTTA_ORANGE, -0.4f),
    CHALK(MapColor.QUARTZ, -0.4f),
    TUFF(MapColor.TERRACOTTA_GRAY, -0.4f),
    RHYOLITE(MapColor.TERRACOTTA_LIGHT_GRAY, 0f),
    BASALT(MapColor.COLOR_BLACK, 0f),
    ANDESITE(MapColor.TERRACOTTA_CYAN, 0f),
    DACITE(MapColor.STONE, 0f),
    QUARTZITE(MapColor.TERRACOTTA_WHITE, -0.2f),
    SLATE(MapColor.WOOD, -0.2f),
    PHYLLITE(MapColor.TERRACOTTA_LIGHT_BLUE, -0.2f),
    SCHIST(MapColor.TERRACOTTA_LIGHT_GREEN, -0.2f),
    GNEISS(MapColor.TERRACOTTA_LIGHT_GRAY, -0.2f),
    MARBLE(MapColor.WOOL, -0.2f);

    static final List<String> ROCKS = Arrays.stream(values()).map(stone -> stone.id).toList();

    static float hardness(String rock, float base)
    {
        return base + valueOf(rock.toUpperCase(Locale.ROOT)).modifier;
    }

    static void register()
    {
        ChiselMode.bootstrap();
        OreChisel.register();
        StoneChiseledTrigger.register();
        StoneGenericTrigger.register();
        StoneFalling.register();
        StoneSlide.registerSounds();
        StoneRecipe.register();
        StonePhysics.register();
        for (Stone stone : values())
        {
            stone.registerBlocks();
        }
    }

    private final String id;
    private final MapColor color;
    private final float modifier;

    Stone(MapColor color, float modifier)
    {
        id = name().toLowerCase(Locale.ROOT);
        this.color = color;
        this.modifier = modifier;
    }

    private Properties stone(Properties p)
    {
        return p.mapColor(color).sound(BlockSoundSets.STONE).instrument(NoteBlockInstrument.BASEDRUM);
    }

    private Properties solid(Properties p, float strength)
    {
        return stone(p).strength(strength + modifier, 10).requiresCorrectToolForDrops();
    }

    private static Properties trim(Properties p)
    {
        return p.mapColor(MapColor.STONE).sound(BlockSoundSets.STONE).strength(1.5f, 10).requiresCorrectToolForDrops();
    }

    private void registerBlocks()
    {
        final Block raw = LFC.block("rock/raw/" + id, p -> new StoneRaw(solid(p, 6.5f)));
        LFC.block("rock/hardened/" + id, p -> new RotatedPillarBlock(solid(p, 8)));
        LFC.block("rock/spike/" + id, p -> new StoneSpike(solid(p, 4)));
        LFC.blockOnly("rock/rope_anchor/" + id, p -> new StoneRopeAnchor(solid(p, 4), id));
        LFC.block("rock/aqueduct/" + id, p -> new StoneAqueduct(solid(p, 6.5f)));
        LFC.block("rock/chiseled/" + id, p -> new Block(solid(p, 8)));
        LFC.block("rock/gravel/" + id, p -> new StoneSlide(p.mapColor(color).sound(BlockSoundSets.GRAVEL).instrument(NoteBlockInstrument.SNARE).strength(2 + modifier)));
        LFC.block("rock/loose/" + id, p -> new StoneLoose(stone(p)));
        LFC.block("rock/mossy_loose/" + id, p -> new StoneLoose(stone(p)));
        LFC.block("rock/pressure_plate/" + id, p -> new PressurePlateBlock(BlockSetType.STONE, stone(p).noCollision().strength(0.5f).requiresCorrectToolForDrops()) {});
        LFC.block("rock/button/" + id, p -> new ButtonBlock(BlockSetType.STONE, 20, stone(p).noCollision().strength(0.5f)) {});
        if (modifier >= 0) // Intrusive and extrusive igneous rocks
        {
            LFC.block("rock/magma/" + id, p -> new Hydrothermal.Magma(p.mapColor(MapColor.NETHER).requiresCorrectToolForDrops().lightLevel(s -> 6).randomTicks().strength(0.5f)));
        }

        trim("raw", raw);
        for (String type : List.of("smooth", "cracked_bricks", "cobble", "bricks"))
        {
            final String path = "rock/" + type + "/" + id;
            final Block base = LFC.block(path, p -> type.equals("cobble") ? new StoneSlide(solid(p, 5.5f)) : new Block(solid(p, 6.5f)));
            trim(type, base);
            if (type.equals("cobble") || type.equals("bricks"))
            {
                StoneMoss.register(path, p -> solid(p, 6.5f), Stone::trim);
            }
        }
    }

    private void trim(String type, Block base)
    {
        final String path = "rock/" + type + "/" + id;
        LFC.block(path + "_slab", p -> new SlabBlock(trim(p)));
        LFC.block(path + "_stairs", p -> new StairBlock(base.defaultBlockState(), trim(p)) {});
        LFC.block(path + "_wall", p -> new WallBlock(trim(p)));
    }
}

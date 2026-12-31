/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ColorRGBA;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ColoredFallingBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

final class Masonry
{
    static void register()
    {
        LFC.block("fire_clay_block",p -> new Block(p.mapColor(MapColor.CLAY).strength(0.6f).sound(BlockSoundSets.GRAVEL)));
        LFC.block("aggregate",Aggregate::new);
        Wattle.register();
    }
    /** Upstream aggregate keeps gravel particles but lets the generic landslide system handle gravity. */
    private static final class Aggregate extends ColoredFallingBlock
    {
        Aggregate(Properties p) { super(new ColorRGBA(-8356741),Properties.ofFullCopy(net.minecraft.world.level.block.Blocks.GRAVEL)
            .setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK,LFC.id("aggregate")))
            .strength(0.6f).sound(BlockSoundSets.GRAVEL)); }
        @Override protected void onPlace(BlockState s,Level l,BlockPos p,BlockState old,boolean moved) {}
        @Override protected BlockState updateShape(BlockState s,LevelReader l,ScheduledTickAccess t,BlockPos p,Direction d,BlockPos n,BlockState neighbor,RandomSource r) { return s; }
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r) {}
    }
    private Masonry() {}
}

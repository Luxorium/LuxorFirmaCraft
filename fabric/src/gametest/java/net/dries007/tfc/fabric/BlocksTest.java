/* Licensed under the EUPL, Version 1.2. Adapted from src/test BlocksTest. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.material.Fluids;

public class BlocksTest
{
    @GameTest
    public void blockEntityFactoriesAndLavaTicks(GameTestHelper test)
    {
        var invalid = new ArrayList<String>();
        for (var block : BuiltInRegistries.BLOCK)
        {
            var id = BuiltInRegistries.BLOCK.getKey(block);
            if (!id.getNamespace().equals("tfc")) continue;
            var state = block.defaultBlockState();
            if (block instanceof EntityBlock factory)
            {
                if (block instanceof ThatchBed)
                {
                    var foot = state.setValue(ThatchBed.PART, BedPart.FOOT);
                    test.assertTrue(factory.newBlockEntity(BlockPos.ZERO, foot) == null, "Thatch bed foot duplicates head storage");
                    state = state.setValue(ThatchBed.PART, BedPart.HEAD);
                }
                var entity = factory.newBlockEntity(BlockPos.ZERO, state);
                if (!state.hasBlockEntity() || entity == null || !entity.getType().isValid(state)) invalid.add(id.toString());
            }
            for (var variant : block.getStateDefinition().getPossibleStates())
                if (variant.getFluidState().is(Fluids.LAVA) && !variant.isRandomlyTicking())
                {
                    invalid.add(id + " does not tick lava");
                    break;
                }
        }
        test.assertTrue(invalid.isEmpty(), "Block entity or lava tick " + invalid);
        test.succeed();
    }

    @GameTest
    public void mineableTags(GameTestHelper test)
    {
        var exceptions = Set.of("placed_item", "pit_kiln", "scraping", "candle", "candle_cake", "cake",
            "hot_poured_glass", "glass_basin", "poured_glass");
        var tools = List.of(BlockTags.MINEABLE_WITH_AXE, BlockTags.MINEABLE_WITH_PICKAXE,
            BlockTags.MINEABLE_WITH_SHOVEL, BlockTags.MINEABLE_WITH_HOE);
        var missing = new ArrayList<String>();
        for (var block : BuiltInRegistries.BLOCK)
        {
            var id = BuiltInRegistries.BLOCK.getKey(block);
            String path = id.getPath();
            if (!id.getNamespace().equals("tfc") || block instanceof LiquidBlock || block.defaultDestroyTime() <= 0
                || exceptions.contains(path) || path.startsWith("candle/") || path.startsWith("candle_cake/") || path.endsWith("_poured_glass")) continue;
            if (tools.stream().noneMatch(block.defaultBlockState()::is)) missing.add(path);
        }
        test.assertTrue(missing.isEmpty(), "Missing mineable tags " + missing);
        test.succeed();
    }
}

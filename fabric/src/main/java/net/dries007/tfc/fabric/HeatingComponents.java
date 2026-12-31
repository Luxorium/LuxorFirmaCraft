/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.material.MapColor;

/** Metal components shared by heating, forging and the mechanical devices. */
final class HeatingComponents
{
    static void register()
    {
        LFC.item("brass_mechanisms", Item::new);
        LFC.block("fireproof_door", p -> new DoorBlock(BlockSetType.COPPER,
            p.sound(BlockSoundSets.COPPER).mapColor(MapColor.COLOR_BROWN).strength(2f, 6f).noOcclusion()) {});
        LFC.block("steel_pipe", HeatingPipe::new);
        LFC.block("steel_rope_anchor", HeatingRope.Anchor::new);
        LFC.blockOnly("rope", HeatingRope.Ground::new);
        LFC.blockOnly("hanging_rope", HeatingRope.Hanging::new);
        LFC.item("rope", HeatingRope.ItemRope::new);
        Block crank = LFC.block("crankshaft", HeatingCrankshaft::new);
        HeatingCrankshaft.type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("crankshaft"),
            FabricBlockEntityTypeBuilder.create(HeatingCrankshaft.Data::new, crank).build());
    }
    private HeatingComponents() {}
}

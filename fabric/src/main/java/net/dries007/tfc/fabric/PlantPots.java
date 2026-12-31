/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Saved potted plant states use vanilla emptying, filling, pick and block loot behavior. */
final class PlantPots
{
    static void register()
    {
        Geology.template("plant_pots").entrySet().forEach(entry -> {
            final String name=entry.getKey(); final Block content=LFC.block(entry.getValue().getAsString());
            LFC.blockOnly(name, ignored -> new FlowerPotBlock(content,BlockBehaviour.Properties.ofFullCopy(Blocks.POTTED_OAK_SAPLING)
                .setId(ResourceKey.create(Registries.BLOCK,LFC.id(name)))));
        });
    }
}

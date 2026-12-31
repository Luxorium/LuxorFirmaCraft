/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;

/** Upstream fire values for blocks whose registrations do not expose NeoForge's extended properties. */
final class StoneFlammability
{
    private StoneFlammability() {}

    /** Invoke after TFC crop, plant, wood, and building blocks have all been registered. */
    static void register()
    {
        final FlammableBlockRegistry registry = FlammableBlockRegistry.getDefaultInstance();
        for (Block block : BuiltInRegistries.BLOCK)
        {
            final var id = BuiltInRegistries.BLOCK.getKey(block);
            if (!id.getNamespace().equals("tfc")) continue;
            final Rates rates = rates(id.getPath());
            if (rates != null) registry.add(block, rates.spread(), rates.flammability());
            else if (id.getPath().startsWith("plant/golden_bamboo")) registry.remove(block);
        }
    }

    record Rates(int spread, int flammability) {}
    static Rates rates(String path)
    {
        if (path.equals("thatch") || path.equals("thatch_bed")) return new Rates(100, 50);
        if (path.equals("plant/dead_berry_bush") || path.equals("plant/dead_banana_plant") || path.equals("plant/dead_cane")) return new Rates(90, 120);
        if (path.startsWith("crop/") || path.startsWith("dead_crop/") || path.startsWith("wood/twig/")
            || path.equals("wattle") || path.startsWith("wattle/") || path.equals("log_pile") || path.equals("nest_box")) return new Rates(30, 60);
        if (path.startsWith("wood/fallen_leaves/")) return new Rates(60, 100);
        if (path.startsWith("wood/bookshelf/") || path.startsWith("wood/scribing_table/") || path.startsWith("wood/sewing_table/")) return new Rates(30, 20);
        if (path.equals("composter")) return new Rates(90, 60);
        if (path.equals("plant/banana_plant")) return new Rates(30, 60);
        if (path.startsWith("plant/") && path.indexOf("/", 6) < 0)
        {
            final String fruit = path.substring(6).replaceFirst("_(bush|bush_cane|leaves|sapling|branch|growing_branch)$", "");
            if (!path.endsWith(fruit) && (BerryPlants.isBush(fruit) || BerryPlants.isTree(fruit))) return path.endsWith("_branch") ? new Rates(5, 5) : new Rates(30, 60);
        }
        return null;
    }
}

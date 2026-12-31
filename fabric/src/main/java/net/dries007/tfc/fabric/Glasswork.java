/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;

/** Registration kept separate so the common initializer can order component and item setup. */
final class Glasswork
{
    static void register()
    {
        GlassOperations.register();
        GlassworkingRecipe.register();
        GlassBatchRecipe.register();
        GlassPour.register();
        LFC.item("blowpipe", p -> new BlowpipeItem(p.stacksTo(1), false));
        LFC.item("blowpipe_with_glass", p -> new BlowpipeItem(p.stacksTo(1).component(GlassOperations.TYPE, GlassOperations.EMPTY), true));
        LFC.item("ceramic_blowpipe_with_glass", p -> new BlowpipeItem(p.stacksTo(1).component(GlassOperations.TYPE, GlassOperations.EMPTY), true));
        for (String name : new String[]{"silica_glass_batch", "hematitic_glass_batch", "olivine_glass_batch", "volcanic_glass_batch", "lens", "jacks", "paddle", "wool_cloth"})
            LFC.item(name, Item::new);
        // The gem saw is a durable mining tool as well as a glassworking implement.
        ToolMaterial bronze = new ToolMaterial(BlockTags.INCORRECT_FOR_IRON_TOOL, 1300, 7.3f, 4f, 13,
            TagKey.create(Registries.ITEM, LFC.id("metal_tool_repair_materials")));
        LFC.item("gem_saw", p -> new KnappingTools.Digger(p.tool(bronze,
            TagKey.create(Registries.BLOCK, LFC.id("mineable/glass_saw")), -4.8f, -2f, 0f)));
    }
}

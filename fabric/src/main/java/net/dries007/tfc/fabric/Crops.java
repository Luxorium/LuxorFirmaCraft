/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

final class Crops
{
    record Definition(String name, float n, float p, float k, int maxAge, int singleMax, boolean tall, boolean stick, boolean flooded, boolean spreading, boolean pickable) {}
    static final ThreadLocal<Definition> BUILD = new ThreadLocal<>();
    private static final List<Definition> DEFINITIONS = new ArrayList<>();

    static void register()
    {
        try (var input = Crops.class.getClassLoader().getResourceAsStream("tfc/crops/species.json"))
        {
            if (input == null) throw new IllegalStateException("Missing TFC crop definitions");
            JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonArray().forEach(node -> {
                final var j = node.getAsJsonObject();
                DEFINITIONS.add(new Definition(j.get("name").getAsString(), j.get("n").getAsFloat(), j.get("p").getAsFloat(), j.get("k").getAsFloat(), j.get("max_age").getAsInt(), j.get("single_max").getAsInt(), j.get("tall").getAsBoolean(), j.get("stick").getAsBoolean(), j.get("flooded").getAsBoolean(), j.get("spreading").getAsBoolean(), j.get("pickable").getAsBoolean()));
            });
        }
        catch (java.io.IOException e) { throw new IllegalStateException("Cannot read TFC crop definitions", e); }
        final List<Block> crops = new ArrayList<>();
        for (Definition def : DEFINITIONS)
        {
            final var flammable = net.fabricmc.fabric.api.registry.FlammableBlockRegistry.getDefaultInstance();
            BUILD.set(def);
            try
            {
                final Block crop = LFC.blockOnly("crop/" + def.name(), p -> new CropPlant(p, def));
                final Block dead = LFC.blockOnly("dead_crop/" + def.name(), p -> new CropDead(p, def));
                flammable.add(crop, 60, 30);
                flammable.add(dead, 60, 30);
                crops.add(crop);
                LFC.item("seeds/" + def.name(), p -> new BlockItem(crop, p));
            }
            finally { BUILD.remove(); }
            final Block wild = LFC.block("wild_crop/" + def.name(), p -> def.spreading() ? new WildPlant.SpreadingCrop(p, def.name())
                : def.tall() ? new WildPlant.TallCrop(p) : def.flooded() ? new CropWildRice(p) : new WildPlant.Crop(p));
            flammable.add(wild, 60, 30);
        }
        CropData.type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("crop"),
            FabricBlockEntityTypeBuilder.create(CropData::new, crops.toArray(Block[]::new)).build());
        CropYield.register();
    }

    static net.minecraft.world.level.block.state.BlockBehaviour.Properties properties(net.minecraft.world.level.block.state.BlockBehaviour.Properties p)
    {
        return p.mapColor(MapColor.PLANT).noCollision().noOcclusion().strength(0.4f).sound(BlockSoundSets.CROP).randomTicks().pushReaction(PushReaction.POPPED);
    }
}

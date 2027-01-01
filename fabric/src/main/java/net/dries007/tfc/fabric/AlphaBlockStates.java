/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * A 26.4 palette stores a default state as a bare block ID. When a block's default changes,
 * that ID must be expanded before decoding an older Fabric chunk. Original NeoForge states
 * carry their own named properties. Keep the palette order and packed indices unchanged.
 */
public final class AlphaBlockStates
{
    private static final String VERSION = "tfc:block_state_version";
    private static final int CURRENT = 1;

    public static void mark(CompoundTag root)
    {
        root.putInt(VERSION, CURRENT);
    }

    public static void upgrade(CompoundTag root)
    {
        if (root.getIntOr(VERSION, 0) >= CURRENT) return;
        for (Tag section : root.getListOrEmpty("sections"))
        {
            if (!(section instanceof CompoundTag data)) continue;
            final ListTag palette = data.getCompoundOrEmpty("block_states").getListOrEmpty("palette");
            for (int i = 0; i < palette.size(); i++)
            {
                final Tag entry = palette.get(i);
                if (entry instanceof CompoundTag state && state.contains("properties"))
                {
                    final String id = state.getStringOr("id", "");
                    if (id.startsWith("tfc:rock/loose/") || id.startsWith("tfc:rock/mossy_loose/") || id.startsWith("tfc:ore/small_"))
                    {
                        final CompoundTag props = state.getCompoundOrEmpty("properties");
                        // A current or salt water encoded by the old fluid property is more specific.
                        if (props.getStringOr("waterlogged", "false").equals("true") && props.getStringOr("fluid", "empty").equals("empty"))
                            props.putString("fluid", "water");
                        props.remove("waterlogged");
                    }
                    continue;
                }
                final String id = entry instanceof CompoundTag state ? state.getStringOr("", state.getStringOr("id", "")) : entry.asString().orElse("");
                if (!id.startsWith("tfc:")) continue;
                final Map<String, String> defaults = previousDefaults(id.substring(4));
                if (defaults.isEmpty()) continue;
                final CompoundTag expanded = new CompoundTag(), properties = new CompoundTag();
                expanded.putString("id", id);
                defaults.forEach(properties::putString);
                expanded.put("properties", properties);
                palette.set(i, expanded);
            }
        }
        mark(root);
    }

    private static Map<String, String> previousDefaults(String path)
    {
        if (path.startsWith("wood/sign/")) return Map.of("rotation", "8", "waterlogged", "false");
        if (path.startsWith("wood/hanging_sign/")) return Map.of("rotation", "8", "attached", "false", "waterlogged", "false");
        if (path.startsWith("wood/clutch/")) return Map.of("axis", "x", "powered", "false");
        if (path.startsWith("wood/encased_axle/")) return Map.of("axis", "x");
        return switch (path)
        {
            case "plant/blackberry_bush", "plant/blueberry_bush", "plant/elderberry_bush", "plant/raspberry_bush",
                 "plant/snowberry_bush", "plant/bunchberry_bush", "plant/gooseberry_bush", "plant/cloudberry_bush",
                 "plant/strawberry_bush", "plant/wintergreen_berry_bush", "plant/banana_plant" -> Map.of("stage", "0", "lifecycle", "healthy");
            case "plant/cranberry_bush" -> Map.of("stage", "0", "lifecycle", "healthy", "fluid", "empty");
            case "plant/blackberry_bush_cane", "plant/blueberry_bush_cane", "plant/elderberry_bush_cane", "plant/raspberry_bush_cane" ->
                Map.of("stage", "0", "lifecycle", "healthy", "facing", "north");
            case "plant/anemone_green", "plant/anemone_purple", "plant/barnacles", "plant/mussels" ->
                Map.of("open", "false", "fluid", "empty", "north", "false", "east", "false", "south", "false", "west", "false", "up", "false", "down", "false");
            case "wild_crop/melon", "wild_crop/pumpkin" ->
                Map.of("mature", "false", "north", "false", "east", "false", "south", "false", "west", "false");
            case "pit_kiln" -> Map.of("stage", "17");
            case "powderkeg" -> Map.of("lit", "false", "powered", "false", "sealed", "false");
            default -> Map.of();
        };
    }
}

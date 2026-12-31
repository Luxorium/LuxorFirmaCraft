/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** Structure patterns and representative blocks from the original guide registration. */
final class FieldGuideStructures
{
    private static final String BRICKS = "tfc:rock/bricks/granite";
    private static final String AXLE = "tfc:wood/axle/oak";
    private static final String CHANNEL = "tfc:channel";
    private static final String TABLE = "tfc:mold_table";

    static JsonObject get(String key)
    {
        final String name = key.startsWith("tfc:") ? key.substring(4) : key;
        return switch (name)
        {
            case "rock_anvil" -> withPreview(frame(new String[][] {{" 0 "}, {"RAR"}},
                "0", "minecraft:air", "R", "tfc:rock/raw/gabbro", "A", "tfc:rock/anvil/gabbro"), "rock_anvil");
            case "bloomery" -> frame(new String[][] {{" S ", "SAS", " S "}, {"SBS", "SAS", " S "}, {" S ", " 0 ", "   "}},
                "S", BRICKS, "0", BRICKS, "B", "tfc:bloomery[facing=north]", "A", "minecraft:air");
            case "charcoal_forge" -> frame(new String[][] {{" S ", "S0S", " S "}, {"   ", " S ", "   "}},
                "S", "tfc:rock/cobble/quartzite", "0", "tfc:charcoal_pile[layers=7]");
            case "blast_furnace" -> frame(new String[][] {{"RRR", "R R", "RRR"}, {"   ", " 0 ", "   "}},
                "R", "tfc:reinforced_fire_bricks", "0", "tfc:blast_furnace");
            case "full_blast_furnace" -> frame(new String[][] {{"RRR", "R R", "RRR"}, {"RRR", "R R", "RRR"},
                {"RRR", "R R", "RRR"}, {"RRR", "R R", "RRR"}, {"RRR", "R R", "RRR"},
                {"   ", " 0B", "   "}, {"   ", " C ", "   "}}, "R", "tfc:reinforced_fire_bricks",
                "0", "tfc:blast_furnace", "B", "tfc:bellows", "C", "tfc:crucible");
            case "channel_casting" -> frame(new String[][] {{"     ", "   R ", "   | ", " S-+c", "     "},
                {"  XXX", "  XFX", "  0XX", "CNXXX", "  XXX"}, {"     ", "     ", "XXX  ", "XXX  ", "XXX  "}},
                "R", "tfc:crucible[east=true]", "F", "tfc:charcoal_forge", "X", BRICKS, "0", BRICKS,
                "|", CHANNEL + "[west=true,east=true]", "-", CHANNEL + "[south=true,north=true]",
                "+", CHANNEL + "[south=true,north=true,west=true]", "S", CHANNEL + "[south=true]",
                "N", CHANNEL + "[north=true]", "C", TABLE + "[south=true]", "c", TABLE + "[north=true]");
            case "windmill" -> frame(new String[][] {{"             "}, {"             "}, {"             "}, {"             "},
                {"             "}, {"             "}, {"      0      "}, {"             "}, {"             "},
                {"             "}, {"             "}, {"             "}, {"             "}}, "0", "tfc:wood/windmill/oak[count=5]");
            case "water_wheel" -> withPreview(frame(new String[][] {{"     "}, {"     "}, {"  0  "}, {"WWWWW"}, {"WWWWW"}},
                "0", "tfc:wood/water_wheel/oak", "W", "minecraft:water"), "water_wheel");
            case "clutch_off", "clutch_on" -> frame(new String[][] {{"     ", "     ", "     "}, {"  RL ", "  0  ", "AACAA"}},
                "L", "minecraft:lever[facing=north,face=floor,powered=" + name.endsWith("on") + "]",
                "R", "minecraft:redstone_wire[east=side,north=none,south=side,west=none,power=" + (name.endsWith("on") ? 15 : 0) + "]",
                "0", "minecraft:redstone_wire[east=side,north=none,south=none,west=side,power=" + (name.endsWith("on") ? 14 : 0) + "]",
                "C", "tfc:wood/clutch/oak[axis=z,powered=" + name.endsWith("on") + "]", "A", AXLE + "[axis=z]");
            case "crankshaft" -> frame(new String[][] {{" A ", "S0 ", "   "}}, "A", AXLE + "[axis=x]",
                "0", "tfc:crankshaft[part=base,facing=north]", "S", "tfc:crankshaft[part=shaft,facing=north]");
            case "rotating_quern" -> frame(new String[][] {{"T"}, {"0"}, {" "}}, "T", AXLE + "[axis=y]", "0", "tfc:quern");
            default -> null;
        };
    }

    private static JsonObject frame(String[][] layers, String... mappings)
    {
        final JsonObject result = new JsonObject();
        final JsonArray pattern = new JsonArray();
        for (String[] rows : layers)
        {
            final JsonArray layer = new JsonArray();
            for (String row : rows) layer.add(row);
            pattern.add(layer);
        }
        final JsonObject blocks = new JsonObject();
        for (int i = 0; i + 1 < mappings.length; i += 2) blocks.addProperty(mappings[i], mappings[i + 1]);
        result.add("pattern", pattern);
        result.add("mapping", blocks);
        return result;
    }

    private static JsonObject withPreview(JsonObject frame, String name)
    {
        frame.addProperty("preview", name);
        return frame;
    }
}

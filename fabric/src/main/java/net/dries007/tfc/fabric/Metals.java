/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import com.google.gson.Gson;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import org.jetbrains.annotations.Nullable;

import net.dries007.tfc.fabric.common.component.heat.HeatDefinition;
import net.dries007.tfc.fabric.util.data.DataManagers;
import net.dries007.tfc.fabric.util.data.FluidHeat;

public final class Metals
{
    private static final java.util.Set<String> TRIMS = java.util.Set.of("silver", "sterling_silver", "gold", "rose_gold", "bismuth");
    public record Melt(String metal, int amount, float temperature) {}
    public record Heat(float capacity, float forgingTemperature, float weldingTemperature) {}
    private record Fluid(float temperature, float specificHeat) {}
    record Ratio(double min, double max) {}
    record Alloy(String result, Map<String, Ratio> ingredients) {}
    private record Tables(Map<String, Fluid> heat, List<Alloy> alloys, Map<String, Melt> melts,
                          Set<String> durability, Map<String, Heat> items) {}

    private static final Tables DATA = read();

    private static Tables read()
    {
        try (var input = Metals.class.getResourceAsStream("/tfc/metals.json");
             var reader = new InputStreamReader(Objects.requireNonNull(input, "Missing metal data"), StandardCharsets.UTF_8))
        {
            return new Gson().fromJson(reader, Tables.class);
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    static Rarity rarity(String metal)
    {
        return switch (metal)
        {
            case "blue_steel", "red_steel" -> Rarity.EPIC;
            case "black_steel", "weak_blue_steel", "weak_red_steel", "high_carbon_blue_steel", "high_carbon_red_steel" -> Rarity.RARE;
            case "steel", "weak_steel", "high_carbon_black_steel" -> Rarity.UNCOMMON;
            default -> Rarity.COMMON;
        };
    }

    static void register()
    {
        AlloyRecipe.register();
        MetallurgyRecipes.register();
        HeatComponent.register();
        MetalPlating.register();
        for (String metal : DATA.heat.keySet())
        {
            final Rarity rarity = rarity(metal);
            for (String form : List.of("ingot", "double_ingot", "rod", "sheet", "double_sheet"))
            {
                final String path = "metal/" + form + "/" + metal;
                if (DATA.melts.containsKey(path))
                {
                    LFC.item(path, p -> new Item((form.equals("ingot") && TRIMS.contains(metal) ? p.trimMaterial(Gems.trim(metal)) : p).rarity(rarity)));
                }
            }
            if (DATA.melts.containsKey("metal/block/" + metal))
            {
                MetalBlocks.register(metal, DATA.melts.containsKey("metal/exposed_block/" + metal));
            }
        }
        MetalStructures.register();
    }

    public static @Nullable Melt melt(ItemStack stack)
    {
        if (stack.isEmpty()) return null;
        final Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!id.getNamespace().equals(LFC.MOD_ID)) return null;
        final Melt melt = DATA.melts.get(id.getPath());
        if (melt != null && DATA.durability.contains(id.getPath()) && stack.isDamageableItem() && stack.getMaxDamage() > 0)
        {
            final int units = (int) (melt.amount * (1 - (float) stack.getDamageValue() / stack.getMaxDamage()));
            return units > 0 ? new Melt(melt.metal, units, melt.temperature) : null;
        }
        return melt;
    }

    public static @Nullable Heat heat(ItemStack stack)
    {
        if (stack.isEmpty()) return null;
        final Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        final HeatDefinition def = DataManagers.heat(stack);
        if (def != null) return new Heat(def.heatCapacity(), def.forgingTemperature(), def.weldingTemperature());
        return id.getNamespace().equals(LFC.MOD_ID) ? DATA.items.get(id.getPath()) : null;
    }

    public static float temperature(String metal)
    {
        final Identifier fluid = MetalAlloy.fluidId(metal);
        final FluidHeat definition = fluid == null ? null : FluidHeat.get(fluid);
        if (definition != null) return definition.meltTemperature();
        return DATA.heat.getOrDefault(metal, DATA.heat.get("unknown")).temperature;
    }

    public static float specificHeat(String metal)
    {
        final Identifier fluid = MetalAlloy.fluidId(metal);
        final FluidHeat definition = fluid == null ? null : FluidHeat.get(fluid);
        if (definition != null) return definition.specificHeatCapacity();
        return DATA.heat.getOrDefault(metal, DATA.heat.get("unknown")).specificHeat;
    }

    static boolean exists(String metal)
    {
        if (DATA.heat.containsKey(metal)) return true;
        final Identifier fluid = MetalAlloy.fluidId(metal);
        return fluid != null && BuiltInRegistries.FLUID.getOptional(fluid).isPresent() && FluidHeat.get(fluid) != null;
    }

    static Set<String> names()
    {
        return DATA.heat.keySet();
    }

    static List<Alloy> alloys()
    {
        return DATA.alloys;
    }
}

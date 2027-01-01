/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;

final class TFCPlacementModifiers
{
    static void register()
    {
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("flat_enough"), FlatEnoughPlacement.CODEC);
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("underground"), UndergroundPlacement.CODEC);
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("carving_mask"), BoundedCarvingMaskPlacement.CODEC);
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("climate"), ClimateModifier.CODEC);
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("intertidal"), IntertidalPlacement.CODEC);
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("volcano"), CinderConePlacement.CODEC);
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("tuff_cone"), TuffRingPlacement.CODEC);
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("tuya"), TuyaPlacement.CODEC);
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("stratovolcano"), StratovolcanoPlacement.CODEC);
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("atoll"), AtollPlacement.CODEC);
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("near_fluid"), NearFluidPlacement.CODEC);
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("shallow_water"), ShallowWaterPlacement.CODEC);
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("on_top"), OnTopPlacement.CODEC);
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("no_solid_neighbors"), NoSolidNeighborsPlacement.CODEC);
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("ocean_ridge"), OceanRidgePlacement.CODEC);
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.carver;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

public final class TFCCarvers
{
    public static void register()
    {
        Registry.register(BuiltInRegistries.CARVER_TYPE, Identifier.fromNamespaceAndPath("tfc", "cave"), TFCCaveCarver.CODEC);
        Registry.register(BuiltInRegistries.CARVER_TYPE, Identifier.fromNamespaceAndPath("tfc", "canyon"), TFCCanyonCarver.CODEC);
    }
    private TFCCarvers() {}
}

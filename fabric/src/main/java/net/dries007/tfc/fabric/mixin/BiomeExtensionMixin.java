/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import net.dries007.tfc.fabric.BiomeExtensionBridge;
import net.dries007.tfc.fabric.world.biome.BiomeExtension;
import net.dries007.tfc.fabric.world.biome.TFCBiomes;

@Mixin(Biome.class)
abstract class BiomeExtensionMixin implements BiomeExtensionBridge
{
    @Unique private Registry<Biome> tfc$registry;
    @Unique private @Nullable BiomeExtension tfc$cached;
    @Override public synchronized @Nullable BiomeExtension tfc$extension(RegistryAccess registries)
    {
        Registry<Biome> registry = registries.lookupOrThrow(Registries.BIOME);
        if (tfc$registry != registry)
        {
            var id = registry.getKey((Biome) (Object) this);
            tfc$cached = id == null ? null : TFCBiomes.extensions().getValue(id);
            tfc$registry = registry;
        }
        return tfc$cached;
    }
}

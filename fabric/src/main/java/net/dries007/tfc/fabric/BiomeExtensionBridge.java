/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.RegistryAccess;
import org.jspecify.annotations.Nullable;
import net.dries007.tfc.fabric.world.biome.BiomeExtension;

/** Cached TFC extension for a biome in a particular registry set. */
public interface BiomeExtensionBridge
{
    @Nullable BiomeExtension tfc$extension(RegistryAccess registries);
}

/* Adapted from TFC BiomeColorsAccessor, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin.client;

import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.world.level.ColorResolver;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BiomeColors.class)
public interface BiomeColorsAccessor
{
    @Mutable @Final @Accessor("WATER_COLOR_RESOLVER")
    static void lfc$setWaterColor(ColorResolver resolver) { throw new AssertionError(); }
}

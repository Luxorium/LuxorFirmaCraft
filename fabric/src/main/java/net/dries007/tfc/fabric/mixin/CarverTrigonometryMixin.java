/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.carver.CanyonWorldCarver;
import net.minecraft.world.level.levelgen.carver.CaveWorldCarver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.dries007.tfc.fabric.LegacyWorldgenMath;

/**
 * 26.4 rounds to the nearest sine table entry, while 1.21 truncated. Tunnels accumulate the difference along their length.
 * TFC terrain needs the original result. Other generators keep the engine's own.
 */
@Mixin({CaveWorldCarver.class, CanyonWorldCarver.class})
public abstract class CarverTrigonometryMixin
{
    @Redirect(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;sin(D)F"))
    private float tfc$sin(double value) { return LegacyWorldgenMath.carving() ? LegacyWorldgenMath.sin((float) value) : Mth.sin(value); }

    @Redirect(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;cos(D)F"))
    private float tfc$cos(double value) { return LegacyWorldgenMath.carving() ? LegacyWorldgenMath.cos((float) value) : Mth.cos(value); }
}

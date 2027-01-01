/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric.mixin;

import net.minecraft.server.dedicated.DedicatedServerProperties;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.dries007.tfc.fabric.Geology;

@Mixin(DedicatedServerProperties.class)
public abstract class DedicatedServerPropertiesMixin
{
    @Redirect(method = "<init>", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/levelgen/presets/WorldPresets;NORMAL:Lnet/minecraft/resources/ResourceKey;", opcode = Opcodes.GETSTATIC))
    private static ResourceKey<WorldPreset> changeDefaultWorldType()
    {
        // An explicit level-type in server.properties still takes precedence.
        return Geology.defaultPreset();
    }
}

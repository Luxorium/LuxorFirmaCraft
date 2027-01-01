/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.dries007.tfc.fabric.ClimateStructurePlacement;

@Mixin(StructureCheck.class)
public abstract class StructureCheckMixin
{
    @Shadow @Final private ChunkGenerator chunkGenerator;
    @Shadow @Final private RandomState randomState;

    @Redirect(method = "checkStart", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/structure/placement/StructurePlacement;applyAdditionalChunkRestrictions(IIJ)Z"))
    private boolean tfc$checkClimateForLocate(StructurePlacement placement, int x, int z, long seed)
    {
        return placement.applyAdditionalChunkRestrictions(x, z, seed)
            && (!(placement instanceof ClimateStructurePlacement climate) || climate.canLocate(chunkGenerator, randomState, x, z));
    }
}

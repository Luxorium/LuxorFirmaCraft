/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric.mixin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.LevelLoadListener;
import net.minecraft.world.level.storage.ServerLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.dries007.tfc.fabric.SpawnPlacement;

@Mixin(MinecraftServer.class)
abstract class SpawnInitialMixin
{
    @Inject(method = "setInitialSpawn", at = @At("HEAD"), cancellable = true)
    private static void tfc$setInitialSpawn(ServerLevel level, ServerLevelData data, boolean bonusChest,
        boolean debugWorld, LevelLoadListener listener, CallbackInfo ci)
    {
        if (SpawnPlacement.setInitialSpawn(level, data, bonusChest, debugWorld, listener)) ci.cancel();
    }
}

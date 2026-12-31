/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.commands.Commands;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.flag.FeatureFlagSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.dries007.tfc.fabric.util.data.DataManagers;

@Mixin(ReloadableServerResources.class)
abstract class ServerResourceLoadMixin
{
    @Inject(method = "loadResources", at = @At("RETURN"), cancellable = true)
    private static void tfc$bindDefinitions(ResourceManager resources, LayeredRegistryAccess<RegistryLayer> registries,
        List<Registry.PendingTags<?>> pendingTags, FeatureFlagSet features, Commands.CommandSelection commands,
        PermissionSet permissions, Executor preparation, Executor application,
        CallbackInfoReturnable<CompletableFuture<ReloadableServerResources>> callback)
    {
        callback.setReturnValue(callback.getReturnValue().thenApply(loaded -> {
            DataManagers.bind(loaded.getRecipeManager(), resources);
            return loaded;
        }));
    }
}

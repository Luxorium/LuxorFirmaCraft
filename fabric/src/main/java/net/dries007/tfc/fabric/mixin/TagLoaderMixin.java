/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import com.mojang.datafixers.util.Either;
import net.minecraft.tags.TagLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.dries007.tfc.fabric.SelfTests;

@Mixin(TagLoader.class)
abstract class TagLoaderMixin
{
    // TagLoader normally logs a bad entry and silently leaves the tag out of the registry.
    @Inject(method = "tryBuildTag", at = @At("RETURN"))
    private void tfc$validateTag(CallbackInfoReturnable<Either<?, ?>> result)
    {
        if (SelfTests.ENABLED && result.getReturnValue().left().isPresent())
            throw new IllegalStateException("Unresolved tag entries: " + result.getReturnValue().left().orElseThrow());
    }
}

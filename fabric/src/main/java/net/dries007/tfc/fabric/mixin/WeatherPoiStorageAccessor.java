/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;
import java.util.Optional;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
@Mixin(SectionStorage.class)
public interface WeatherPoiStorageAccessor
{
    @Invoker("getOrLoad") Optional<?> tfc$getOrLoad(long section);
}

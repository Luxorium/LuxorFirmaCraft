/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.BooleanSupplier;
import net.fabricmc.loader.api.FabricLoader;

/** Resolve the optional API on the client and read the live VR state on each use. */
final class VivecraftIntegration
{
    private static final BooleanSupplier DESKTOP = () -> false;

    static BooleanSupplier detect()
    {
        if (!FabricLoader.getInstance().isModLoaded("vivecraft")) return DESKTOP;
        try
        {
            final Class<?> api = Class.forName("org.vivecraft.api.client.VRClientAPI");
            final Method instance = api.getMethod("instance");
            final Method active = api.getMethod("isVRActive");
            return () -> {
                try { return Boolean.TRUE.equals(active.invoke(instance.invoke(null))); }
                catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) { return false; }
            };
        }
        catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable)
        {
            try
            {
                final Field running = Class.forName("org.vivecraft.client_vr.VRState").getField("VR_RUNNING");
                return () -> {
                    try { return running.getBoolean(null); }
                    catch (IllegalAccessException | LinkageError | RuntimeException ignored) { return false; }
                };
            }
            catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return DESKTOP; }
        }
    }

    private VivecraftIntegration() {}
}

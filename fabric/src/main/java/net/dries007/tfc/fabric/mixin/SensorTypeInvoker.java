/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import java.util.function.Supplier;
import net.minecraft.world.entity.ai.sensing.Sensor;
import net.minecraft.world.entity.ai.sensing.SensorType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(SensorType.class)
public interface SensorTypeInvoker
{
    @Invoker("<init>")
    static <S extends Sensor<?>> SensorType<S> tfc$create(Supplier<S> factory) { throw new AssertionError(); }
}

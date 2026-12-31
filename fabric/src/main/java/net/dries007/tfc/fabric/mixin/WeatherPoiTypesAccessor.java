/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
@Mixin(PoiTypes.class)
public interface WeatherPoiTypesAccessor
{
    @Invoker("registerBlockStates")
    static void tfc$registerBlockStates(Holder<PoiType> type, Set<BlockState> states) { throw new AssertionError(); }
}

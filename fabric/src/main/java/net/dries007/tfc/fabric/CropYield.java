/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProvider;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProviders;

record CropYield(Holder<ContextFloatProvider> min, Holder<ContextFloatProvider> max) implements ContextIntProvider
{
    static final MapCodec<CropYield> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        ContextFloatProviders.CODEC.fieldOf("min").forGetter(CropYield::min),
        ContextFloatProviders.CODEC.fieldOf("max").forGetter(CropYield::max)
    ).apply(i, CropYield::new));

    static void register() { Registry.register(BuiltInRegistries.CONTEXT_INT_PROVIDER_TYPE, LFC.id("crop_yield_uniform"), CODEC); }
    @Override public void validate(net.minecraft.world.level.storage.loot.ValidationContext context)
    {
        net.minecraft.world.level.storage.loot.Validatable.validateHolder(context, "min", min);
        net.minecraft.world.level.storage.loot.Validatable.validateHolder(context, "max", max);
    }
    @Override public MapCodec<CropYield> codec() { return CODEC; }
    @Override public int getIntUnsafe(LootContext context)
    {
        final var entity = context.getOptional(LootContextParams.BLOCK_ENTITY);
        final float low = min.value().getFloat(context);
        if (entity instanceof CropData crop)
            return net.minecraft.util.Mth.floor(net.minecraft.util.Mth.lerp(crop.yield(), low, max.value().getFloat(context)));
        return net.minecraft.util.Mth.floor(low);
    }
}

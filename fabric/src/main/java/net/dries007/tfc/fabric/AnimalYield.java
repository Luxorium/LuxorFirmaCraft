/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.Validatable;
import net.minecraft.world.level.storage.loot.ValidationContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProvider;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProviders;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider;

record AnimalYield(Holder<ContextFloatProvider> min, Holder<ContextFloatProvider> max) implements ContextIntProvider
{
    static final MapCodec<AnimalYield> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        ContextFloatProviders.CODEC.fieldOf("min").forGetter(AnimalYield::min),
        ContextFloatProviders.CODEC.fieldOf("max").forGetter(AnimalYield::max)).apply(i, AnimalYield::new));
    static void register() { Registry.register(BuiltInRegistries.CONTEXT_INT_PROVIDER_TYPE, LFC.id("animal_yield"), CODEC); }
    @Override public MapCodec<AnimalYield> codec() { return CODEC; }
    @Override public void validate(ValidationContext context)
    {
        Validatable.validateHolder(context, "min", min); Validatable.validateHolder(context, "max", max);
    }
    @Override public int getIntUnsafe(LootContext context)
    {
        float low = min.value().getFloat(context);
        var entity = context.getOptional(LootContextParams.THIS_ENTITY);
        float size, familiarity;
        if (entity instanceof LivestockAnimal animal) { size = animal.geneticSize(); familiarity = animal.familiarity(); }
        else if (entity instanceof EquineMount equine) { size = equine.tfcAnimal().geneticSize; familiarity = equine.tfcAnimal().familiarity; }
        else if (entity instanceof RabbitAnimal rabbit) { size = rabbit.geneticSize; familiarity = rabbit.familiarity(); }
        else return Mth.floor(low);
        var player = context.getOptional(LootContextParams.LAST_DAMAGE_PLAYER);
        if (player != null) size += Mth.clampedMap((float)player.getAttributeValue(Attributes.ATTACK_DAMAGE), 0, 16, 1, 8);
        if (familiarity > .5f) size += Mth.clampedMap(familiarity, .5f, 1f, 1, 8);
        return Mth.floor(Mth.lerp(Mth.clampedMap(size, 1, 46, 0, 1), low, max.value().getFloat(context)));
    }
}

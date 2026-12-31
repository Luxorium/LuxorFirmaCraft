/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Optional;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.Items;

record NestEgg(boolean fertilized,long hatchDay,Optional<CompoundTag> entity)
{
    static final Codec<NestEgg> CODEC=RecordCodecBuilder.create(i -> i.group(
        Codec.BOOL.optionalFieldOf("fertilized",false).forGetter(NestEgg::fertilized),
        Codec.LONG.optionalFieldOf("hatch_day",-1L).forGetter(NestEgg::hatchDay),
        CompoundTag.CODEC.optionalFieldOf("entity").forGetter(NestEgg::entity)).apply(i,NestEgg::new));
    static final NestEgg EMPTY=new NestEgg(false,-1,Optional.empty());
    static final DataComponentType<NestEgg> TYPE=DataComponentType.<NestEgg>builder().persistent(CODEC)
        .networkSynchronized(ByteBufCodecs.fromCodecWithRegistriesTrusted(CODEC)).build();
    static void register()
    {
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,LFC.id("egg"),TYPE);
        DefaultItemComponentEvents.MODIFY.register(context -> context.modify(Items.EGG, builder -> builder.set(TYPE,EMPTY)));
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Optional;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.advancements.predicates.entity.EntityPredicate;
import net.minecraft.advancements.triggers.SimpleCriterionTrigger;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

final class FishingAdvancements extends SimpleCriterionTrigger<FishingAdvancements.Instance>
{
    private static final FishingAdvancements HOOKED=new FishingAdvancements(), STABBED=new FishingAdvancements(), FED=new FishingAdvancements();
    private static final Codec<Instance> CODEC=RecordCodecBuilder.create(i->i.group(
        LootItemCondition.CODEC.optionalFieldOf("player").forGetter(Instance::player),
        EntityPredicate.CODEC.fieldOf("entity").forGetter(Instance::entity)
    ).apply(i,Instance::new));
    static void register()
    {
        Registry.register(BuiltInRegistries.TRIGGER_TYPES,LFC.id("hooked_entity"),HOOKED);
        Registry.register(BuiltInRegistries.TRIGGER_TYPES,LFC.id("stab_entity"),STABBED);
        Registry.register(BuiltInRegistries.TRIGGER_TYPES,LFC.id("fed_animal"),FED);
    }
    static void hooked(ServerPlayer player,Entity entity) { HOOKED.trigger(player,criterion->criterion.entity.matches(player,entity)); }
    /** Call when feeding an animal has made it more familiar with the player. */
    static void fed(net.minecraft.world.entity.player.Player player,Entity entity) { if(player instanceof ServerPlayer server) FED.trigger(server,criterion->criterion.entity.matches(server,entity)); }
    static void stabbed(ServerPlayer player,Entity entity) { STABBED.trigger(player,criterion->criterion.entity.matches(player,entity)); }
    @Override public Codec<Instance> codec() { return CODEC; }
    record Instance(Optional<Holder<LootItemCondition>> player,EntityPredicate entity) implements SimpleInstance {}
}

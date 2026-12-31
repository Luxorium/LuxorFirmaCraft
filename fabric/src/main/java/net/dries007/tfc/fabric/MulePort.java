/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.equine.AbstractChestedHorse;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
final class MulePort extends DonkeyPort {
    static EntityType<MulePort> TYPE;
    static void register(){ResourceKey<EntityType<?>> key=ResourceKey.create(Registries.ENTITY_TYPE,LFC.id("mule"));TYPE=Registry.register(BuiltInRegistries.ENTITY_TYPE,key,EntityType.Builder.of(MulePort::new,MobCategory.CREATURE).sized(1.3964844f,1.6f).eyeHeight(1.52f).passengerAttachments(1.2125f).clientTrackingRange(8).build(key));FabricDefaultAttributeRegistry.register(TYPE,AbstractChestedHorse.createBaseChestedHorseAttributes());LFC.item("spawn_egg/mule",p->new SpawnEggItem(p.spawns(TYPE)));}
    private MulePort(EntityType<? extends MulePort> type,Level level){super(type,level);}
    @Override protected SoundEvent getAmbientSound(){return SoundEvents.MULE_AMBIENT;}
    @Override protected SoundEvent getAngrySound(){return SoundEvents.MULE_ANGRY;}
    @Override protected SoundEvent getDeathSound(){return SoundEvents.MULE_DEATH;}
    @Override protected SoundEvent getEatingSound(){return SoundEvents.MULE_EAT;}
    @Override protected SoundEvent getHurtSound(DamageSource source){return SoundEvents.MULE_HURT;}
}

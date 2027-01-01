/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.Entity;

/** Pregnancy is shown while inspecting animals, and follows entity tracking. */
final class FamiliarityView
{
    private static final net.fabricmc.fabric.api.attachment.v1.AttachmentType<Boolean> PREGNANT =
        AttachmentRegistry.create(LFC.id("familiarity_pregnant"), builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
    static void bootstrap() {}
    static float cap(Entity entity)
    {
        if (entity instanceof LivestockAnimal animal) return animal.animalConfig().familiarityCap().get().floatValue();
        if (entity instanceof RabbitAnimal rabbit) return rabbit.mammal().inner().familiarityCap().get().floatValue();
        if (entity instanceof EquineMount equine) return equine.tfcAnimal().mammal().inner().familiarityCap().get().floatValue();
        return 1;
    }
    static boolean pregnant(Entity entity) { return ((AttachmentTarget) entity).getAttachedOrElse(PREGNANT, false); }
    static void update(Entity entity, boolean pregnant)
    {
        final AttachmentTarget target = (AttachmentTarget) entity;
        if (pregnant != target.getAttachedOrElse(PREGNANT, false)) target.setAttached(PREGNANT, pregnant);
    }
    private FamiliarityView() {}
}

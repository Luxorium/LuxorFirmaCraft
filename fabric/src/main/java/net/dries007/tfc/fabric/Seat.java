/* Adapted from TFC's Seat, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** An invisible mount holding an animal in place on a block. It vanishes as soon as nothing sits on it. */
final class Seat extends Entity
{
    static EntityType<Seat> TYPE;

    static void register()
    {
        var key = ResourceKey.<EntityType<?>>create(Registries.ENTITY_TYPE, LFC.id("seat"));
        TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.of(Seat::new, MobCategory.MISC).sized(.1f, .1f).clientTrackingRange(4).updateInterval(20).build(key));
    }
    Seat(EntityType<?> type, Level level) { super(type, level); noPhysics = true; }

    static void sit(ServerLevel level, BlockPos pos, Entity sitter)
    {
        final Seat seat = TYPE.create(level, EntitySpawnReason.TRIGGERED); if (seat == null) return;
        seat.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + .5); level.addFreshEntity(seat); sitter.startRiding(seat);
    }
    static Entity sitting(Level level, BlockPos pos)
    {
        final List<Seat> seats = level.getEntitiesOfClass(Seat.class, new AABB(pos)); return seats.isEmpty() ? null : seats.getFirst().getFirstPassenger();
    }
    @Override public void tick() { super.tick(); if (!level().isClientSide() && !isVehicle()) discard(); }
    @Override protected Vec3 getPassengerAttachmentPoint(Entity entity, EntityDimensions dimensions, float scale) { return new Vec3(0, -.25, 0); }
    @Override protected boolean repositionEntityAfterLoad() { return false; }
    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) { return false; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
    @Override protected void readAdditionalSaveData(ValueInput in) {}
    @Override protected void addAdditionalSaveData(ValueOutput out) {}
}

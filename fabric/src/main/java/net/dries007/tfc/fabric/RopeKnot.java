/* Adapted from TFC's RopeKnot, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The loose end of a rope: tied to an anchor, and held by the player about to throw it. */
final class RopeKnot extends LeashFenceKnotEntity implements Leashable
{
    static EntityType<RopeKnot> TYPE;
    private LeashData leash;

    static void register()
    {
        var key = ResourceKey.<EntityType<?>>create(Registries.ENTITY_TYPE, LFC.id("rope_knot"));
        TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<RopeKnot>of(RopeKnot::new, MobCategory.MISC).noSave().sized(.375f, .5f).eyeHeight(.0625f)
            .clientTrackingRange(10).updateInterval(Integer.MAX_VALUE).build(key));
    }
    RopeKnot(EntityType<? extends LeashFenceKnotEntity> type, Level level) { super(type, level); }

    static RopeKnot tie(ServerLevel level, BlockPos pos, Player player)
    {
        if (!level.getEntitiesOfClass(RopeKnot.class, new AABB(pos).inflate(1), knot -> knot.getPos().equals(pos)).isEmpty()) return null;
        final RopeKnot knot = new RopeKnot(TYPE, level); knot.setPos(pos.getX(), pos.getY(), pos.getZ()); level.addFreshEntity(knot);
        knot.playPlacementSound(); knot.setLeashedTo(player, true); return knot;
    }
    /** Only the knot knows who holds it, so search around the player. */
    static RopeKnot heldBy(Player player)
    {
        final var knots = player.level().getEntitiesOfClass(RopeKnot.class, new AABB(player.blockPosition()).inflate(7), knot -> knot.getLeashHolder() == player);
        return knots.isEmpty() ? null : knots.getFirst();
    }
    @Override public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) { return InteractionResult.PASS; }
    @Override public ItemStack getPickResult() { return new ItemStack(LFC.item("rope")); }
    @Override public boolean survives()
    {
        final Entity holder = getLeashHolder();
        return holder != null && holder.distanceToSqr(this) <= 256 && HeatingRope.canPlaceRopeOn(level(), pos, level().getBlockState(pos));
    }
    @Override public LeashData getLeashData() { return leash; }
    @Override public void setLeashData(LeashData data) { leash = data; }
    @Override protected void addAdditionalSaveData(ValueOutput out) { writeLeashData(out, leash); }
    @Override protected void readAdditionalSaveData(ValueInput in) { readLeashData(in); }
    @Override public boolean checkElasticInteractions(Entity holder, LeashData data) { return false; }
    @Override public void remove(RemovalReason reason)
    {
        if (!level().isClientSide() && reason.shouldDestroy() && isLeashed()) removeLeash(); // The rope is still in the player's hand
        super.remove(reason);
    }
}

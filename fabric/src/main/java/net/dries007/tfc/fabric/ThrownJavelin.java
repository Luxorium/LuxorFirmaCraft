/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

final class ThrownJavelin extends AbstractArrow
{
    private static final EntityDataAccessor<Boolean> GLOW=SynchedEntityData.defineId(ThrownJavelin.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<ItemStack> ITEM=SynchedEntityData.defineId(ThrownJavelin.class,EntityDataSerializers.ITEM_STACK);
    static EntityType<ThrownJavelin> TYPE;
    private boolean dealtDamage;
    private CompoundTag unresolvedItem;
    static void register()
    {
        ResourceKey<EntityType<?>> key=ResourceKey.create(Registries.ENTITY_TYPE,LFC.id("thrown_javelin"));
        TYPE=Registry.register(BuiltInRegistries.ENTITY_TYPE,key,EntityType.Builder.<ThrownJavelin>of(ThrownJavelin::new,MobCategory.MISC)
            .sized(.5f,.5f).clientTrackingRange(4).updateInterval(20).build(key));
    }
    ThrownJavelin(EntityType<? extends ThrownJavelin> type,Level level) { super(type,level); }
    ThrownJavelin(Level level,LivingEntity owner,ItemStack stack)
    {
        super(TYPE,owner,level,stack,null); setItem(stack); entityData.set(GLOW,stack.hasFoil());
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(GLOW,false); b.define(ITEM,ItemStack.EMPTY); }
    ItemStack item() { return entityData.get(ITEM).copy(); }
    boolean foil() { return entityData.get(GLOW); }
    void setItem(ItemStack stack) { entityData.set(ITEM,stack.copy()); setPickupItemStack(stack.copy()); }
    @Override public void tick() { if (inGroundTime>4) dealtDamage=true; super.tick(); }
    @Override protected void onHitEntity(EntityHitResult hit)
    {
        Entity target=hit.getEntity(),owner=getOwner();
        if (!(level() instanceof ServerLevel server)) return;
        if (owner instanceof ServerPlayer player) FishingAdvancements.stabbed(player,target);
        float damage=KnappingTools.thrownDamage(item(),8f);
        DamageSource source=damageSources().trident(this,owner==null?this:owner);
        damage=EnchantmentHelper.modifyDamage(server,getWeaponItem(),target,source,damage); dealtDamage=true;
        if (target.hurtServer(server,source,damage))
        {
            if (target.getType()==EntityTypes.ENDERMAN) return;
            EnchantmentHelper.doPostAttackEffectsWithItemSource(server,target,source,getWeaponItem());
            if (target instanceof LivingEntity living) { doKnockback(living,source); doPostHurtEffects(living); }
        }
        setDeltaMovement(getDeltaMovement().multiply(-.01,-.1,-.01)); playSound(SoundEvents.TRIDENT_HIT,1f,1f);
    }
    @Override public ItemStack getWeaponItem() { return getPickupItemStackOrigin(); }
    @Override protected boolean tryPickup(Player player) { return unresolvedItem==null && (super.tryPickup(player) || isNoPhysics() && ownedBy(player) && player.getInventory().add(getPickupItem())); }
    @Override protected void tickDespawn() { if (unresolvedItem==null && pickup!=Pickup.ALLOWED) super.tickDespawn(); }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return true; }
    @Override protected EntityHitResult findHitEntity(Vec3 start,Vec3 end) { return dealtDamage || unresolvedItem!=null ? null : super.findHitEntity(start,end); }
    @Override protected float getWaterInertia() { return .99f; }
    @Override protected SoundEvent getDefaultHitGroundSoundEvent() { return TFCSounds.JAVELIN_HIT_GROUND.get(); }
    @Override protected ItemStack getPickupItem() { return item(); }
    @Override protected ItemStack getDefaultPickupItem() { return new ItemStack(LFC.item("stone/javelin/sedimentary")); }
    @Override protected void readAdditionalSaveData(ValueInput in)
    {
        super.readAdditionalSaveData(in);
        var raw=in.read("item",CompoundTag.CODEC); var decoded=in.read("item",ItemStack.CODEC);
        unresolvedItem=raw.isPresent() && decoded.isEmpty() ? raw.get().copy() : null;
        decoded.ifPresent(this::setItem); entityData.set(GLOW,in.getBooleanOr("glow",!item().isEmpty() && item().hasFoil()));
        dealtDamage=in.getBooleanOr("dealtDamage",false);
    }
    @Override protected void addAdditionalSaveData(ValueOutput out)
    {
        super.addAdditionalSaveData(out);
        if (unresolvedItem!=null) out.store("item",CompoundTag.CODEC,unresolvedItem);
        else if (!item().isEmpty()) out.store("item",ItemStack.CODEC,item());
        out.putBoolean("glow",foil()); out.putBoolean("dealtDamage",dealtDamage);
    }
}

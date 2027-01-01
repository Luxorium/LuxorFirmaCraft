/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.mixin.FishingHookAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

public final class PortFishingHook extends FishingHook
{
    private static final EntityDataAccessor<ItemStack> BAIT=SynchedEntityData.defineId(PortFishingHook.class,EntityDataSerializers.ITEM_STACK);
    static EntityType<PortFishingHook> TYPE;
    private float strength=.04f;
    private long lastPulled;
    int exhaustion;
    static void register()
    {
        FishingBait.register();
        ResourceKey<EntityType<?>> key=ResourceKey.create(Registries.ENTITY_TYPE,LFC.id("fishing_bobber"));
        TYPE=Registry.register(BuiltInRegistries.ENTITY_TYPE,key,EntityType.Builder.<PortFishingHook>of(PortFishingHook::new,MobCategory.MISC)
            .noSave().noSummon().sized(.25f,.25f).clientTrackingRange(4).updateInterval(5).build(key));
    }
    public PortFishingHook(EntityType<? extends PortFishingHook> type,Level level) { super(type,level); }
    PortFishingHook(Player player,ServerLevel level,float strength,ItemStack bait)
    {
        this(TYPE,level); setOwner(player);
        float pitch=player.getXRot(), yaw=player.getYRot();
        float c=Mth.cos(-yaw*((float)Math.PI/180f)-(float)Math.PI), s=Mth.sin(-yaw*((float)Math.PI/180f)-(float)Math.PI);
        float v=-Mth.cos(-pitch*((float)Math.PI/180f)), h=Mth.sin(-pitch*((float)Math.PI/180f));
        snapTo(player.getX()-s*.3,player.getEyeY(),player.getZ()-c*.3,yaw,pitch);
        Vec3 motion=new Vec3(-s,Math.clamp(-(h/v),-5f,5f),-c); double len=motion.length();
        motion=motion.multiply(.6/len+.5+random.nextGaussian()*.0045,.6/len+.5+random.nextGaussian()*.0045,.6/len+.5+random.nextGaussian()*.0045);
        setDeltaMovement(motion); setYRot((float)(Mth.atan2(motion.x,motion.z)*180/Math.PI));
        setXRot((float)(Mth.atan2(motion.y,motion.horizontalDistance())*180/Math.PI)); yRotO=getYRot(); xRotO=getXRot();
        this.strength=strength; entityData.set(BAIT,bait.copy());
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { super.defineSynchedData(builder); builder.define(BAIT,ItemStack.EMPTY); }
    ItemStack bait() { return entityData.get(BAIT).copy(); }
    void hook(Entity target) { ((FishingHookAccess)(Object)this).lfc$setHookedEntity(target); }
    @Override public void tick()
    {
        // A fish can take the bait after landing. Vanilla only enters this state in flight.
        if (getHookedIn() != null)
            ((FishingHookAccess) (Object) this).tfc$state(FishingHook.FishHookState.HOOKED_IN_ENTITY);
        super.tick();
        final Entity hooked = getHookedIn();
        if (hooked != null && !hooked.isRemoved()) setPos(hooked.getX(), hooked.getY(.8), hooked.getZ());
        if (exhaustion>0) exhaustion--;
    }
    /** Called by the vanilla-hook compatibility mixin before its vanilla-only rod check. */
    public boolean stopIfInvalid(Player player)
    {
        if (player.canInteractWithLevel() && (player.getMainHandItem().getItem() instanceof FishingRodItem || player.getOffhandItem().getItem() instanceof FishingRodItem)
            && distanceToSqr(player)<=1024) return false;
        discard(); return true;
    }
    @Override public int retrieve(ItemStack stack)
    {
        Player player=getPlayerOwner(); long diff=level().getGameTime()-lastPulled;
        if (diff<25)
        {
            exhaustion+=(int)((25-diff)*2);
            if (exhaustion>100)
            {
                if (player!=null && level().isClientSide()) player.sendOverlayMessage(Component.translatable("tfc.fishing.pulled_too_hard"));
                eatBait(); playSound(SoundEvents.ITEM_BREAK,1f,.5f+random.nextFloat()); discard(); return 1;
            }
            playSound(SoundEvents.FISHING_BOBBER_THROW,1f,.5f+random.nextFloat());
        }
        lastPulled=level().getGameTime();
        if (!level().isClientSide() && player!=null && !stopIfInvalid(player))
        {
            Entity hooked=getHookedIn();
            if (hooked!=null)
            {
                pullEntity(hooked); if (hooked instanceof AbstractFish) player.awardStat(Stats.FISH_CAUGHT,1);
                if (player instanceof ServerPlayer serverPlayer) FishingAdvancements.hooked(serverPlayer,hooked);
                level().broadcastEntityEvent(this,(byte)31);
            }
            if (hooked==null || hooked.isRemoved()) discard();
            return onGround() ? 2 : 1;
        }
        return 0;
    }
    @Override protected void pullEntity(Entity target)
    {
        Entity owner=getOwner(); if (owner==null) return;
        double dx=owner.getX()-getX(),dy=owner.getY()-getY(),dz=owner.getZ()-getZ();
        if (dy>0 && dx<5 && dz<5) dy=4;
        target.setDeltaMovement(new Vec3(dx,dy,dz).normalize().scale(strength));
    }
    void eatBait()
    {
        Player player=getPlayerOwner(); if (player==null) return;
        ItemStack rod=player.getMainHandItem().getItem() instanceof FishingRod ? player.getMainHandItem()
            : player.getOffhandItem().getItem() instanceof FishingRod ? player.getOffhandItem() : ItemStack.EMPTY;
        if (!rod.isEmpty()) rod.remove(FishingBait.TYPE);
        playSound(SoundEvents.GENERIC_EAT,1f,1f);
    }
    @Override protected void addAdditionalSaveData(ValueOutput out)
    {
        super.addAdditionalSaveData(out); out.putLong("lastPulled",lastPulled); out.putInt("exhaustion",exhaustion); out.putFloat("strength",strength);
        if (!bait().isEmpty()) out.store("bait",ItemStack.CODEC,bait());
    }
    @Override protected void readAdditionalSaveData(ValueInput in)
    {
        super.readAdditionalSaveData(in); lastPulled=in.getLongOr("lastPulled",0); exhaustion=in.getIntOr("exhaustion",0); strength=in.getFloatOr("strength",.04f);
        entityData.set(BAIT,in.read("bait",ItemStack.CODEC).orElse(ItemStack.EMPTY));
    }
}

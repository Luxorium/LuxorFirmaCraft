/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.entity.vehicle.boat.ChestBoat;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;
import net.dries007.tfc.fabric.common.component.size.Size;

/** Original species-specific boats, chest boats and TFC chest minecart. */
final class WoodVehicles
{
    static final Map<String,EntityType<PlainBoat>> BOATS=new LinkedHashMap<>();
    static final Map<String,EntityType<CargoBoat>> CHEST_BOATS=new LinkedHashMap<>();
    static EntityType<CargoCart> CART;
    static EntityType<HoldingCart> HOLDING;
    private static final net.minecraft.tags.TagKey<Item> HOLDABLE=net.minecraft.tags.TagKey.create(Registries.ITEM,LFC.id("minecart_holdable"));
    static void register(Iterable<String> species)
    {
        ResourceKey<EntityType<?>> cartKey=ResourceKey.create(Registries.ENTITY_TYPE,LFC.id("chest_minecart"));
        CART=Registry.register(BuiltInRegistries.ENTITY_TYPE,cartKey,EntityType.Builder.of(CargoCart::new,MobCategory.MISC).sized(.98f,.7f).passengerAttachments(.1875f).clientTrackingRange(8).build(cartKey));
        ResourceKey<EntityType<?>> holdingKey=ResourceKey.create(Registries.ENTITY_TYPE,LFC.id("holding_minecart"));
        HOLDING=Registry.register(BuiltInRegistries.ENTITY_TYPE,holdingKey,EntityType.Builder.of(HoldingCart::new,MobCategory.MISC).sized(.98f,.7f).passengerAttachments(.1875f).clientTrackingRange(8).build(holdingKey));
        UseEntityCallback.EVENT.register((player,level,hand,entity,hit)->{
            if(entity.getType()!=net.minecraft.world.entity.EntityTypes.MINECART || !(entity instanceof AbstractMinecart cart) || !player.isShiftKeyDown() || !player.isSecondaryUseActive()) return InteractionResult.PASS;
            ItemStack held=player.getItemInHand(hand); if(!held.is(HOLDABLE)) return InteractionResult.PASS;
            if(level instanceof ServerLevel server) {
                HoldingCart converted=HOLDING.create(server,EntitySpawnReason.CONVERSION); if(converted==null) return InteractionResult.FAIL;
                copyMotion(cart,converted); converted.setHeld(held.copyWithCount(1));
                if(!server.addFreshEntity(converted)) return InteractionResult.FAIL;
                held.consume(1,player); cart.discard();
            }
            return InteractionResult.SUCCESS;
        });
        for(String wood:species) {
            ResourceKey<EntityType<?>> boatKey=ResourceKey.create(Registries.ENTITY_TYPE,LFC.id("boat/"+wood));
            ResourceKey<EntityType<?>> chestKey=ResourceKey.create(Registries.ENTITY_TYPE,LFC.id("chest_boat/"+wood));
            var boat=Registry.register(BuiltInRegistries.ENTITY_TYPE,boatKey,EntityType.Builder.<PlainBoat>of((type,level)->new PlainBoat(type,level,wood),MobCategory.MISC).sized(1.375f,.5625f).clientTrackingRange(10).build(boatKey));
            var chest=Registry.register(BuiltInRegistries.ENTITY_TYPE,chestKey,EntityType.Builder.<CargoBoat>of((type,level)->new CargoBoat(type,level,wood),MobCategory.MISC).sized(1.375f,.5625f).clientTrackingRange(10).build(chestKey));
            BOATS.put(wood,boat); CHEST_BOATS.put(wood,chest);
            LFC.item("wood/boat/"+wood,p->new BoatItem(p.spawns(boat)));
            LFC.item("wood/chest_minecart/"+wood,p->new CartItem(p.stacksTo(1),wood));
        }
    }
    private static boolean valid(ItemStack stack) { return stack.isEmpty() || ItemSizeManager.get(stack).getSize(stack).isEqualOrSmallerThan(Size.LARGE); }
    private static boolean woodChest(ItemStack stack) { return stack.getItem() instanceof BlockItem block && block.getBlock() instanceof WoodChest; }
    private static CompoundTag unreadableInventory(ValueInput input) { return PotterySavedInventory.load(input,"tfc:unused",NonNullList.withSize(18,ItemStack.EMPTY)); }
    private static CompoundTag unreadableStack(ValueInput input,String field) {
        CompoundTag raw=input.read(field,CompoundTag.CODEC).orElse(null);
        if(raw==null || raw.isEmpty()) return null;
        return input.read(field,ItemStack.CODEC).isPresent() ? null : raw;
    }
    private static void saveRawInventory(ValueOutput output,CompoundTag raw) { if(raw!=null && raw.contains("Items")) output.store("Items",PotteryLegacyComponents.RAW_TAG,raw.get("Items")); }
    private static void warning(Player player, Component vehicle) { if(!player.level().isClientSide()) player.sendOverlayMessage(Component.translatable("tfc.fabric.recovery", vehicle)); }
    private static SlotAccess restricted(SlotAccess inner,java.util.function.BooleanSupplier blocked) {
        if(inner==null) return null;
        return new SlotAccess() { @Override public ItemStack get() { return inner.get(); } @Override public boolean set(ItemStack stack) { return !blocked.getAsBoolean() && valid(stack) && inner.set(stack); } };
    }
    private static void copyMotion(AbstractMinecart from,AbstractMinecart to) {
        to.setInitialPos(from.getX(),from.getY(),from.getZ()); to.setYRot(from.getYRot()); to.setXRot(from.getXRot()); to.setDeltaMovement(from.getDeltaMovement());
        if(from.hasCustomName()) to.setCustomName(from.getCustomName());
    }
    static final class HoldingCart extends AbstractMinecart
    {
        private static final EntityDataAccessor<ItemStack> HELD=SynchedEntityData.defineId(HoldingCart.class,EntityDataSerializers.ITEM_STACK);
        private static final EntityDataAccessor<Integer> FUSE=SynchedEntityData.defineId(HoldingCart.class,EntityDataSerializers.INT);
        private CompoundTag unresolved;
        HoldingCart(EntityType<? extends HoldingCart> type,Level level) {super(type,level);}
        @Override protected void defineSynchedData(SynchedEntityData.Builder data) {super.defineSynchedData(data);data.define(HELD,ItemStack.EMPTY);data.define(FUSE,-1);}
        ItemStack held() {return entityData.get(HELD);}
        void setHeld(ItemStack stack) {entityData.set(HELD,stack.copy());}
        @Override protected void readAdditionalSaveData(ValueInput input) {
            super.readAdditionalSaveData(input); unresolved=unreadableStack(input,"holdItem"); setHeld(input.read("holdItem",ItemStack.CODEC).orElse(ItemStack.EMPTY)); entityData.set(FUSE,input.getIntOr("TNTFuse",-1));
        }
        @Override protected void addAdditionalSaveData(ValueOutput output) {
            super.addAdditionalSaveData(output); if(unresolved!=null) output.store("holdItem",CompoundTag.CODEC,unresolved); else if(!held().isEmpty()) output.store("holdItem",ItemStack.CODEC,held()); output.putInt("TNTFuse",fuse());
        }
        @Override public InteractionResult interact(Player player,InteractionHand hand,Vec3 hit) {
            if(unresolved!=null) {warning(player, getName());return InteractionResult.CONSUME;}
            if(player.isSecondaryUseActive() && player.isShiftKeyDown() && player.getItemInHand(InteractionHand.MAIN_HAND).isEmpty()) {
                if(level() instanceof ServerLevel server) {
                    var empty=net.minecraft.world.entity.EntityTypes.MINECART.create(server,EntitySpawnReason.CONVERSION); if(empty==null) return InteractionResult.FAIL;
                    copyMotion(this,empty); if(!server.addFreshEntity(empty)) return InteractionResult.FAIL;
                    player.getInventory().placeItemBackInInventory(held().copy(),net.minecraft.util.Prediction.SERVER_ONLY); setHeld(ItemStack.EMPTY); discard();
                }
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        }
        @Override public ItemStack getPickResult() {return held().copy();}
        @Override protected Item getDropItem() {return Items.MINECART;}
        @Override public BlockState getDisplayBlockState() {
            ItemStack item=held(); if(!(item.getItem() instanceof BlockItem block)) return Blocks.AIR.defaultBlockState();
            BlockState state=block.getBlock().defaultBlockState();
            var properties=item.get(net.minecraft.core.component.DataComponents.BLOCK_STATE); if(properties!=null) state=properties.apply(state);
            if(item.has(Barrel.LEGACY) || item.has(PotteryLegacyComponents.CONTENTS)) for(var property:state.getProperties())
                if(property instanceof net.minecraft.world.level.block.state.properties.BooleanProperty bool && bool.getName().equals("sealed")) state=state.setValue(bool,true);
            if(state.hasProperty(PowderKeg.LIT) && fuse()>=0) state=state.setValue(PowderKeg.LIT,true);
            return state;
        }
        int fuse() {return entityData.get(FUSE);}
        int kegStrength() {return unresolved==null && PowderKegConfig.enabled()?PowderKeg.strength(held(),level().registryAccess()):-1;}
        void prime(ServerLevel server) {if(fuse()<0 && kegStrength()>=0){entityData.set(FUSE,80);if(!isSilent())server.playSound(null,getX(),getY(),getZ(),net.minecraft.sounds.SoundEvents.TNT_PRIMED,net.minecraft.sounds.SoundSource.BLOCKS,1,1);}}
        boolean explodeKeg(ServerLevel server) {int strength=kegStrength();if(strength<0)return false;discard();PowderKeg.explode(server,null,position(),strength);return true;}
        @Override public void activateMinecart(ServerLevel server,int x,int y,int z,boolean powered){if(powered)prime(server);}
        @Override public void tick(){
            super.tick();
            if(level().isClientSide() && fuse()>0) level().addParticle(net.minecraft.core.particles.ParticleTypes.SMOKE,getX(),getY()+.5,getZ(),0,0,0);
            if(level() instanceof ServerLevel server && kegStrength()>=0){int remaining=fuse();if(remaining>0)entityData.set(FUSE,remaining-1);else if(remaining==0){explodeKeg(server);return;}if(horizontalCollision && getDeltaMovement().horizontalDistanceSqr()>=.01)explodeKeg(server);}
        }
        @Override public boolean causeFallDamage(double distance,float multiplier,net.minecraft.world.damagesource.DamageSource source){if(distance>=3 && level() instanceof ServerLevel server && explodeKeg(server))return true;return super.causeFallDamage(distance,multiplier,source);}
        @Override public boolean hurtServer(ServerLevel server,net.minecraft.world.damagesource.DamageSource source,float damage) {if(unresolved!=null)return false;if(source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow arrow && arrow.isOnFire() && explodeKeg(server))return true;return super.hurtServer(server,source,damage);}
        @Override public void destroy(ServerLevel server,net.minecraft.world.damagesource.DamageSource source) {
            if(unresolved!=null) return; if((source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)||source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) && explodeKeg(server)) return; ItemStack drop=held().copy(); super.destroy(server,source); if(!drop.isEmpty()) spawnAtLocation(server,drop);
        }
    }
    static final class PlainBoat extends Boat
    {
        final String wood;
        PlainBoat(EntityType<? extends PlainBoat> type,Level level,String wood) { super(type,level,()->LFC.item("wood/boat/"+wood)); this.wood=wood; }
        @Override public InteractionResult interact(Player player,InteractionHand hand,Vec3 hit) {
            ItemStack held=player.getItemInHand(hand);
            if(woodChest(held)) {
                if(level() instanceof ServerLevel server) {
                    CargoBoat cargo=CHEST_BOATS.get(wood).create(server,EntitySpawnReason.CONVERSION); if(cargo==null) return InteractionResult.PASS;
                    cargo.setInitialPos(getX(),getY(),getZ()); cargo.setYRot(getYRot()); cargo.setXRot(getXRot()); cargo.setDeltaMovement(getDeltaMovement());
                    if(hasCustomName()) cargo.setCustomName(getCustomName());
                    cargo.setChestItem(held.copyWithCount(1));
                    if(!server.addFreshEntity(cargo)) return InteractionResult.FAIL;
                    held.consume(1,player); discard();
                }
                return InteractionResult.SUCCESS;
            }
            return super.interact(player,hand,hit);
        }
    }
    static final class CargoBoat extends ChestBoat
    {
        private static final EntityDataAccessor<ItemStack> CHEST=SynchedEntityData.defineId(CargoBoat.class,EntityDataSerializers.ITEM_STACK);
        private CompoundTag unresolved,unresolvedChest;
        final String wood;
        CargoBoat(EntityType<? extends CargoBoat> type,Level level,String wood) { super(type,level,()->LFC.item("wood/boat/"+wood)); this.wood=wood; }
        @Override protected void defineSynchedData(SynchedEntityData.Builder data) { super.defineSynchedData(data); data.define(CHEST,ItemStack.EMPTY); }
        ItemStack chestItem() { return entityData.get(CHEST); }
        void setChestItem(ItemStack stack) { entityData.set(CHEST,stack.copy()); }
        private boolean blocked() { return unresolved!=null || unresolvedChest!=null; }
        @Override protected void readAdditionalSaveData(ValueInput input) {
            super.readAdditionalSaveData(input); unresolved=unreadableInventory(input); unresolvedChest=unreadableStack(input,"chestItem");
            setChestItem(input.read("chestItem",ItemStack.CODEC).orElse(ItemStack.EMPTY));
        }
        @Override protected void addAdditionalSaveData(ValueOutput output) {
            super.addAdditionalSaveData(output); saveRawInventory(output,unresolved);
            if(unresolvedChest!=null) output.store("chestItem",CompoundTag.CODEC,unresolvedChest); else if(!chestItem().isEmpty()) output.store("chestItem",ItemStack.CODEC,chestItem());
        }
        @Override public int getContainerSize() { return 18; }
        @Override public boolean canPlaceItem(int slot,ItemStack stack) { return !blocked() && valid(stack); }
        @Override public SlotAccess getSlot(int index) { return restricted(super.getSlot(index),this::blocked); }
        @Override public AbstractContainerMenu createMenu(int id,Inventory inv,Player player) {
            if(blocked()) {warning(player, getName()); return null;} if(getContainerLootTable()!=null && player.isSpectator()) return null;
            unpackLootTable(player); return new WoodChest.RestrictedMenu(WoodChest.menu2,id,inv,this,2);
        }
        @Override public boolean hurtServer(ServerLevel server,net.minecraft.world.damagesource.DamageSource source,float damage) { return !blocked() && super.hurtServer(server,source,damage); }
        @Override public void destroy(ServerLevel server,net.minecraft.world.damagesource.DamageSource source) {
            if(blocked()) return; ItemStack chest=chestItem().copy(); super.destroy(server,source); if(!chest.isEmpty()) spawnAtLocation(server,chest);
        }
    }
    static final class CargoCart extends MinecartChest
    {
        private static final EntityDataAccessor<ItemStack> CART_ITEM=SynchedEntityData.defineId(CargoCart.class,EntityDataSerializers.ITEM_STACK);
        private static final EntityDataAccessor<ItemStack> CHEST_ITEM=SynchedEntityData.defineId(CargoCart.class,EntityDataSerializers.ITEM_STACK);
        private CompoundTag unresolved,unresolvedChest,unresolvedCart;
        CargoCart(EntityType<? extends CargoCart> type,Level level) { super(type,level); }
        @Override protected void defineSynchedData(SynchedEntityData.Builder data) {super.defineSynchedData(data);data.define(CART_ITEM,ItemStack.EMPTY);data.define(CHEST_ITEM,ItemStack.EMPTY);}
        void setCartItem(ItemStack stack) {entityData.set(CART_ITEM,stack.copy());}
        void setChestItem(ItemStack stack) {entityData.set(CHEST_ITEM,stack.copy());}
        ItemStack chestItem() {return entityData.get(CHEST_ITEM);}
        private boolean blocked() {return unresolved!=null || unresolvedChest!=null || unresolvedCart!=null;}
        @Override protected void readAdditionalSaveData(ValueInput input) {
            super.readAdditionalSaveData(input); unresolved=unreadableInventory(input); unresolvedChest=unreadableStack(input,"chestItem"); unresolvedCart=unreadableStack(input,"cartItem");
            setChestItem(input.read("chestItem",ItemStack.CODEC).orElse(ItemStack.EMPTY)); setCartItem(input.read("cartItem",ItemStack.CODEC).orElse(ItemStack.EMPTY));
        }
        @Override protected void addAdditionalSaveData(ValueOutput output) {
            super.addAdditionalSaveData(output); saveRawInventory(output,unresolved);
            if(unresolvedChest!=null) output.store("chestItem",CompoundTag.CODEC,unresolvedChest); else if(!chestItem().isEmpty()) output.store("chestItem",ItemStack.CODEC,chestItem());
            ItemStack cart=entityData.get(CART_ITEM); if(unresolvedCart!=null) output.store("cartItem",CompoundTag.CODEC,unresolvedCart); else if(!cart.isEmpty()) output.store("cartItem",ItemStack.CODEC,cart);
        }
        @Override public int getContainerSize() {return 18;}
        @Override public boolean canPlaceItem(int slot,ItemStack stack) {return !blocked() && valid(stack);}
        @Override public SlotAccess getSlot(int index) {return restricted(super.getSlot(index),this::blocked);}
        @Override public ItemStack getPickResult() {ItemStack item=entityData.get(CART_ITEM); return item.isEmpty()?new ItemStack(Items.CHEST_MINECART):item.copy();}
        @Override protected Item getDropItem() {return getPickResult().getItem();}
        @Override public BlockState getDisplayBlockState() {return chestItem().getItem() instanceof BlockItem item ? item.getBlock().defaultBlockState() : Blocks.AIR.defaultBlockState();}
        @Override public AbstractContainerMenu createMenu(int id,Inventory inv) {return blocked() ? null : new WoodChest.RestrictedMenu(WoodChest.menu2,id,inv,this,2);}
        @Override public AbstractContainerMenu createMenu(int id,Inventory inv,Player player) {if(blocked()) {warning(player, getName());return null;} return super.createMenu(id,inv,player);}
        @Override public boolean hurtServer(ServerLevel server,net.minecraft.world.damagesource.DamageSource source,float damage) {return !blocked() && super.hurtServer(server,source,damage);}
        @Override public void destroy(ServerLevel server,net.minecraft.world.damagesource.DamageSource source) {if(!blocked()) super.destroy(server,source);}
    }
    static final class CartItem extends Item
    {
        final String wood;
        CartItem(Properties properties,String wood) {super(properties);this.wood=wood;}
        @Override public InteractionResult useOn(UseOnContext context) {
            Level level=context.getLevel(); BlockPosAndState target=new BlockPosAndState(context);
            if(!target.state.is(BlockTags.RAILS)) return InteractionResult.FAIL;
            if(level instanceof ServerLevel server) {
                RailShape shape=target.state.getBlock() instanceof BaseRailBlock rail ? target.state.getValue(rail.getShapeProperty()) : RailShape.NORTH_SOUTH;
                if(!spawn(server,context.getItemInHand(),target.pos.getX()+.5,target.pos.getY()+.0625+(shape.isSlope()?.5:0),target.pos.getZ()+.5)) return InteractionResult.FAIL;
                server.gameEvent(context.getPlayer(),GameEvent.ENTITY_PLACE,target.pos);
            }
            return InteractionResult.SUCCESS;
        }
        boolean spawn(ServerLevel server,ItemStack held,double x,double y,double z) {
            CargoCart cart=CART.create(server,EntitySpawnReason.SPAWN_ITEM_USE); if(cart==null) return false;
            cart.setInitialPos(x,y,z); cart.setCartItem(held.copyWithCount(1)); cart.setChestItem(new ItemStack(LFC.item("wood/chest/"+wood)));
            if(held.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)) cart.setCustomName(held.getHoverName());
            if(!server.addFreshEntity(cart)) return false; held.shrink(1); return true;
        }
        private record BlockPosAndState(net.minecraft.core.BlockPos pos,BlockState state) {BlockPosAndState(UseOnContext context) {this(context.getClickedPos(),context.getLevel().getBlockState(context.getClickedPos()));}}
    }
    private WoodVehicles() {}
}

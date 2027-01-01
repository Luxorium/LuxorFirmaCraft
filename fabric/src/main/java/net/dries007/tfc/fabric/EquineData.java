/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.mixin.HorseAccessor;
import net.minecraft.world.entity.animal.equine.Variant;
import net.minecraft.world.entity.animal.equine.Markings;
import net.dries007.tfc.fabric.config.animals.MammalConfig;
import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Original calendar-based equine traits and lossless legacy-data handling. */
final class EquineData {
    private static final long DAY=24_000;
    MammalConfig mammal()
    {
        final var config = TFCConfig.server(horse.level());
        if (horse instanceof CamelPort camel) return camel.bactrian() ? config.bactrianCamelConfig.inner() : config.dromedaryCamelConfig;
        if (horse instanceof HorsePort) return config.horseConfig;
        if (horse instanceof MulePort) return config.muleConfig;
        return config.donkeyConfig;
    }
    private static final net.minecraft.resources.Identifier OLD=LFC.id("old_age");
    final AbstractHorse horse; boolean male=true,fertilized,overburdened; int geneticSize=16,uses; byte lastAge=1;
    float familiarity; long birth,old=-1,fed=Long.MIN_VALUE,mated=Long.MIN_VALUE,familiarityTick=Long.MIN_VALUE,pregnant=-1;
    CompoundTag genes,attachments; String spawnType; List<CompoundTag> legacyAttributes; Tag pendingSaddle,pendingArmor,pendingEquipment,pendingHandItems,pendingArmorItems;
    EquineData(AbstractHorse horse){this.horse=horse;}
    void publish(){if(horse instanceof EquineMount m)m.syncTraits();}
    boolean blocked(){return pendingSaddle!=null||pendingArmor!=null||pendingEquipment!=null||pendingHandItems!=null||pendingArmorItems!=null;}
    boolean food(ItemStack stack){return tempting(stack) && (mammal().inner().eatsRottenFood().get() || !(horse.level() instanceof ServerLevel server && Survival.isRotten(server,stack)));}
    boolean tempting(ItemStack stack){String name=horse instanceof CamelPort?"camel_food":horse instanceof HorsePort?"horse_food":horse instanceof MulePort?"mule_food":"donkey_food";return stack.is(TagKey.create(Registries.ITEM,LFC.id(name)));}
    void init(ServerLevel server){long now=CalendarSystem.playerTicks(server);male=horse.getRandom().nextBoolean();birth=LivestockAnimal.randomBirth(now,mammal().inner().adulthoodDays().get(),horse.getRandom());familiarityTick=now;uses=0;geneticSize=4+horse.getRandom().nextInt(15);old=-1;familiarity=0;pregnant=-1;fertilized=false;setSize();updateAge(now);horse.setTamed(false);publish();}
    void setSize(){var scale=horse.getAttribute(Attributes.SCALE);if(scale!=null)scale.setBaseValue(.8+(Math.clamp(geneticSize,1,32)-1)*.4/31);}
    void updateAge(long now){boolean child=now<=birth + mammal().inner().adulthoodDays().get() * LivestockAnimal.DEFAULT_DAY;lastAge=(byte)(old!=-1&&now>old?2:child?0:1);if(horse.isBaby()!=child)horse.setBaby(child);}
    boolean hungry(long now){return fed==Long.MIN_VALUE||fed==-1||now>fed+DAY;}
    boolean ready(long now){return lastAge==1&&!horse.isVehicle()&&!horse.isPassenger()&&horse.isTamed()&&familiarity>=.3f&&!fertilized&&pregnant<=0&&!hungry(now)&&(mated==Long.MIN_VALUE||mated==-1||now>=mated+DAY);}
    InteractionResult feed(Player player,ItemStack stack){
        if(!(horse.level() instanceof ServerLevel server))return InteractionResult.CONSUME;
        long now=CalendarSystem.playerTicks(server);if(!hungry(now)){if(fertilized&&!male)player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("tfc.tooltip.animal.pregnant",horse.getName()));return InteractionResult.FAIL;}
        server.sendParticles(new net.minecraft.core.particles.ItemParticleOption(net.minecraft.core.particles.ParticleTypes.ITEM,net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(stack)),horse.getX()+.5,horse.getEyeY(),horse.getZ(),5,0,0,0,.05);
        final float cap = mammal().inner().familiarityCap().get().floatValue();
        horse.heal(1);fed=familiarityTick=now;if(horse.isBaby()||familiarity<cap){familiarity=Math.min(horse.isBaby()?1f:cap,familiarity+.06f);FishingAdvancements.fed(player,horse);}horse.setTamed(familiarity>.15f);publish();
        if(!player.getAbilities().instabuild){RecipeBowl bowl=stack.get(RecipeBowl.TYPE);var rem=stack.getItem().getCraftingRemainder();if(bowl!=null)player.getInventory().placeItemBackInInventory(bowl.stack().copy(),net.minecraft.util.Prediction.SERVER_ONLY);if(rem!=null)player.getInventory().placeItemBackInInventory(rem.create(),net.minecraft.util.Prediction.SERVER_ONLY);stack.shrink(1);}
        horse.playSound(net.minecraft.sounds.SoundEvents.HORSE_EAT,1f,1f);return InteractionResult.SUCCESS_SERVER;
    }
    void tick(){
        if(!(horse.level() instanceof ServerLevel server)||server.getGameTime()%20!=0)return;
        FamiliarityView.update(horse,fertilized&&pregnant>0);
        long now=CalendarSystem.playerTicks(server);updateAge(now);
        if(familiarity>0&&familiarity<TFCConfig.SERVER.familiarityDecayLimit.get().floatValue()&&familiarityTick!=Long.MIN_VALUE&&familiarityTick!=-1&&now>familiarityTick+2*DAY){long days=(now-familiarityTick-DAY)/DAY;familiarity=Math.max(0,familiarity-.02f*days);familiarityTick+=days*DAY;horse.setTamed(familiarity>.15f);publish();}
        if(lastAge==1&&old==-1&&uses>mammal().inner().uses().get())old=now+(1L+horse.getRandom().nextInt(5))*DAY;
        var speed=horse.getAttribute(Attributes.MOVEMENT_SPEED);if(speed!=null){if(lastAge==2&&!speed.hasModifier(OLD))speed.addTransientModifier(new AttributeModifier(OLD,-.5,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));else if(lastAge!=2&&speed.hasModifier(OLD))speed.removeModifier(OLD);}
        if(overburdened)SurvivalBurden.applyAnimal(horse);
        for(var passenger:horse.getPassengers())if(passenger instanceof net.minecraft.world.entity.LivingEntity living&&SurvivalBurden.isOverburdened(living)){horse.ejectPassengers();horse.makeMad();server.broadcastEntityEvent(horse,(byte)6);if(living instanceof Player p)p.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("tfc.tooltip.animal.horse_angry_overburdened"));break;}
        if(pregnant>0&&fertilized&&Math.floorDiv(CalendarSystem.now(server).ticks(),DAY)>=pregnant+mammal().gestationDays().get())
        {
            final int children = net.minecraft.util.Mth.nextInt(horse.getRandom(), 1, mammal().childCount().get());
            for (int i = 0; i < children; i++)
            {
                AgeableMob baby = offspring(server, horse);
                if (baby != null) { baby.setPos(horse.position()); server.addFreshEntity(baby); }
            }
            fertilized=false; pregnant=-1; uses+=10;
        }
        if(male&&ready(now)&&!(horse instanceof MulePort)&&!(horse instanceof CamelPort)) for(Animal candidate:server.getEntitiesOfClass(Animal.class,horse.getBoundingBox().inflate(8)))if(candidate instanceof EquineMount other&&!other.tfcAnimal().male&&!candidate.isInLove()&&canMate(candidate)){horse.setInLove(null);candidate.setInLove(null);break;}
    }
    boolean canMate(Animal other){if(!(other instanceof EquineMount mount)||horse instanceof MulePort||other instanceof MulePort||horse==other||male==mount.tfcAnimal().male||!(horse.level() instanceof ServerLevel server))return false;
        if(horse instanceof CamelPort || other instanceof CamelPort)if(!(horse instanceof CamelPort a && other instanceof CamelPort b && a.bactrian()==b.bactrian()))return false;long now=CalendarSystem.playerTicks(server);return ready(now)&&mount.tfcAnimal().ready(now);}
    private CompoundTag createGenes(EquineData father){
        final CompoundTag tag=new CompoundTag();tag.putInt("size",geneticSize+father.geneticSize);tag.putBoolean("runt",horse.getRandom().nextInt(20)==0);
        tag.putBoolean("isMule",!(horse instanceof CamelPort)&&horse.getType()!=father.horse.getType());
        if(horse instanceof HorsePort mother&&father.horse instanceof HorsePort sire){tag.putInt("variant1",sire.getVariant().getId());tag.putInt("variant2",mother.getVariant().getId());tag.putInt("markings1",sire.getMarkings().getId());tag.putInt("markings2",mother.getMarkings().getId());}
        for(var attr:List.of(Attributes.MAX_HEALTH,Attributes.JUMP_STRENGTH,Attributes.MOVEMENT_SPEED)){String key=attr==Attributes.MAX_HEALTH?"maxHealth":attr==Attributes.JUMP_STRENGTH?"jumpStrength":"movementSpeed";tag.putDouble(key+"1",father.horse.getAttributeBaseValue(attr));tag.putDouble(key+"2",horse.getAttributeBaseValue(attr));}
        return tag;
    }
    AgeableMob offspring(ServerLevel server,AgeableMob partner){
        if(partner!=horse){if(!(partner instanceof EquineMount mate)||horse instanceof MulePort||partner instanceof MulePort)return null;if(horse instanceof CamelPort || partner instanceof CamelPort)if(!(horse instanceof CamelPort a && partner instanceof CamelPort b && a.bactrian()==b.bactrian()))return null;EquineData female=male?mate.tfcAnimal():this,maleData=male?this:mate.tfcAnimal();if(female.male||female.fertilized)return null;female.fertilized=true;female.pregnant=Math.floorDiv(CalendarSystem.now(server).ticks(),DAY);female.fed=maleData.fed=CalendarSystem.playerTicks(server)-DAY;maleData.uses+=5;female.genes=female.createGenes(maleData);return null;}
        if(male)return null;
        final CompoundTag genes=this.genes==null?createGenes(this):this.genes;
        net.minecraft.world.entity.EntityType<? extends AgeableMob> type=horse instanceof CamelPort c?(c.bactrian()?CamelPort.BACTRIAN:CamelPort.DROMEDARY):horse instanceof MulePort?MulePort.TYPE:genes.getBooleanOr("isMule",false)?MulePort.TYPE:horse instanceof HorsePort?HorsePort.TYPE:DonkeyPort.TYPE;
        AgeableMob child=type.create(server,EntitySpawnReason.BREEDING);if(!(child instanceof EquineMount baby))return null;
        EquineData data=baby.tfcAnimal();data.male=horse.getRandom().nextBoolean();data.birth=data.familiarityTick=CalendarSystem.playerTicks(server);data.familiarity=familiarity<.9f?familiarity/2:familiarity*.9f;data.geneticSize=genes.getBooleanOr("runt",false)?1:Math.clamp(genes.getIntOr("size",32)/2+horse.getRandom().nextInt(7)-3,1,32);data.setSize();data.updateAge(data.birth);child.setBaby(true);data.publish();
        if(child instanceof AbstractHorse h){
            for(var attr:List.of(Attributes.MAX_HEALTH,Attributes.JUMP_STRENGTH,Attributes.MOVEMENT_SPEED)){
                String key=attr==Attributes.MAX_HEALTH?"maxHealth":attr==Attributes.JUMP_STRENGTH?"jumpStrength":"movementSpeed";
                double min=attr==Attributes.MAX_HEALTH?15:attr==Attributes.JUMP_STRENGTH?.4:.1125,max=attr==Attributes.MAX_HEALTH?30:attr==Attributes.JUMP_STRENGTH?1:.3375;
                if(genes.contains(key+"1")&&genes.contains(key+"2")&&h.getAttribute(attr)!=null)h.getAttribute(attr).setBaseValue(AbstractHorse.createOffspringAttribute(genes.getDoubleOr(key+"1",min),genes.getDoubleOr(key+"2",min),min,max,horse.getRandom()));
            }
            if(h instanceof HorsePort && genes.contains("variant1") && genes.contains("variant2") && genes.contains("markings1") && genes.contains("markings2")){
                int colorRoll=horse.getRandom().nextInt(9),markRoll=horse.getRandom().nextInt(5);
                int color=colorRoll<4?genes.getIntOr("variant1",0):colorRoll<8?genes.getIntOr("variant2",0):horse.getRandom().nextInt(net.minecraft.world.entity.animal.equine.Variant.values().length);
                int mark=markRoll<2?genes.getIntOr("markings1",0):markRoll<4?genes.getIntOr("markings2",0):horse.getRandom().nextInt(net.minecraft.world.entity.animal.equine.Markings.values().length);
                ((HorseAccessor) h).tfc$setVariantAndMarkings(Variant.byId(color), Markings.byId(mark));
            }
        }
        return child;
    }
    void load(ValueInput in){
        male=in.getBooleanOr("gender",true);fertilized=in.getBooleanOr("fertilized",false);overburdened=in.getBooleanOr("overburdened",false);lastAge=in.getByteOr("lastAge",(byte)1);geneticSize=in.getIntOr("geneticSize",16);uses=in.getIntOr("uses",0);familiarity=in.getFloatOr("familiarity",0);birth=in.getLongOr("birthTick",0);old=in.getLongOr("oldTick",-1);fed=in.getLongOr("lastFedTick",Long.MIN_VALUE);mated=in.getLongOr("lastMateTick",Long.MIN_VALUE);familiarityTick=in.getLongOr("lastFamiliarityTick",Long.MIN_VALUE);pregnant=in.getLongOr("pregnant",-1);genes=in.read("genes",CompoundTag.CODEC).orElse(null);attachments=in.read("neoforge:attachments",CompoundTag.CODEC).orElse(null);spawnType=in.getString("neoforge:spawn_type").orElse(null);
        boolean migrated=in.getBooleanOr("lfc:equine_migrated",false)||in.getBooleanOr("lfc:vanilla_donkey",false);legacyAttributes=in.read("lfc:legacy_attributes",CompoundTag.CODEC.listOf()).orElse(null);
        if(!migrated){var attrs=in.read("attributes",CompoundTag.CODEC.listOf()).orElse(null);if(attrs!=null){legacyAttributes=attrs;for(CompoundTag value:attrs){Holder<Attribute> a=switch(value.getStringOr("id","").replace("minecraft:generic.","minecraft:")){case "minecraft:max_health"->Attributes.MAX_HEALTH;case "minecraft:movement_speed"->Attributes.MOVEMENT_SPEED;case "minecraft:scale"->Attributes.SCALE;case "minecraft:follow_range"->Attributes.FOLLOW_RANGE;case "minecraft:jump_strength"->Attributes.JUMP_STRENGTH;case "minecraft:oxygen_bonus"->Attributes.OXYGEN_BONUS;default->null;};if(a!=null&&horse.getAttribute(a)!=null)horse.getAttribute(a).setBaseValue(value.getDoubleOr("base",horse.getAttribute(a).getBaseValue()));}horse.setHealth(in.getFloatOr("Health",horse.getHealth()));}}
        Tag equipment=in.read("equipment",PotteryLegacyComponents.RAW_TAG).orElse(null);
        pendingEquipment=equipment!=null && in.read("equipment",net.minecraft.world.entity.EntityEquipment.CODEC).isEmpty()?equipment.copy():null;
        pendingHandItems=restoreLegacyList(in,"HandItems",new EquipmentSlot[]{EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND});
        pendingArmorItems=restoreLegacyList(in,"ArmorItems",new EquipmentSlot[]{EquipmentSlot.FEET,EquipmentSlot.LEGS,EquipmentSlot.CHEST,EquipmentSlot.HEAD});
        pendingSaddle=restoreGear(in,"SaddleItem",EquipmentSlot.SADDLE);pendingArmor=restoreGear(in,"ArmorItem",EquipmentSlot.BODY);
        if(lastAge==0)horse.setBaby(true);horse.setTamed(familiarity>.15f);publish();
    }
    private Tag restoreLegacyList(ValueInput in,String key,EquipmentSlot[] slots){
        Tag raw=in.read(key,PotteryLegacyComponents.RAW_TAG).orElse(null);if(raw==null)return null;
        var decoded=ItemStack.OPTIONAL_CODEC.listOf().parse(in.lookup().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE),raw).result();
        if(decoded.isEmpty()||decoded.get().size()!=slots.length)return raw.copy();
        for(int i=0;i<slots.length;i++)if(!decoded.get().get(i).isEmpty()&&!horse.getItemBySlot(slots[i]).isEmpty()&&!ItemStack.isSameItemSameComponents(decoded.get().get(i),horse.getItemBySlot(slots[i])))return raw.copy();
        for(int i=0;i<slots.length;i++)if(!decoded.get().get(i).isEmpty()&&horse.getItemBySlot(slots[i]).isEmpty())horse.setItemSlot(slots[i],decoded.get().get(i));return null;
    }
    private Tag restoreGear(ValueInput in,String key,EquipmentSlot slot){Tag raw=in.read(key,PotteryLegacyComponents.RAW_TAG).orElse(null);if(raw==null||raw instanceof CompoundTag c&&c.isEmpty())return null;var item=in.read(key,ItemStack.CODEC);if(item.isEmpty())return raw.copy();ItemStack current=horse.getItemBySlot(slot);if(current.isEmpty())horse.setItemSlot(slot,item.get());else if(!ItemStack.isSameItemSameComponents(current,item.get()))return raw.copy();return null;}
    void save(ValueOutput out){out.putBoolean("lfc:equine_migrated",true);out.putBoolean("gender",male);out.putBoolean("fertilized",fertilized);out.putBoolean("overburdened",overburdened);out.putByte("lastAge",lastAge);out.putInt("geneticSize",geneticSize);out.putInt("uses",uses);out.putFloat("familiarity",familiarity);out.putLong("birthTick",birth);out.putLong("oldTick",old);out.putLong("lastFedTick",fed);out.putLong("lastMateTick",mated);out.putLong("lastFamiliarityTick",familiarityTick);out.putLong("pregnant",pregnant);if(genes!=null)out.store("genes",CompoundTag.CODEC,genes);if(attachments!=null)out.store("neoforge:attachments",CompoundTag.CODEC,attachments);if(spawnType!=null)out.putString("neoforge:spawn_type",spawnType);if(legacyAttributes!=null)out.store("lfc:legacy_attributes",CompoundTag.CODEC.listOf(),legacyAttributes);if(pendingSaddle!=null)out.store("SaddleItem",PotteryLegacyComponents.RAW_TAG,pendingSaddle);if(pendingArmor!=null)out.store("ArmorItem",PotteryLegacyComponents.RAW_TAG,pendingArmor);if(pendingEquipment!=null)out.store("equipment",PotteryLegacyComponents.RAW_TAG,pendingEquipment);if(pendingHandItems!=null)out.store("HandItems",PotteryLegacyComponents.RAW_TAG,pendingHandItems);if(pendingArmorItems!=null)out.store("ArmorItems",PotteryLegacyComponents.RAW_TAG,pendingArmorItems);}
}

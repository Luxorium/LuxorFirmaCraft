/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Wild amphibious penguin, with original fish hunting and saved sex/age. */
final class MarinePenguin extends AmphibiousAnimals
{
    static EntityType<MarinePenguin> TYPE;
    private static final TagKey<Item> FOOD=TagKey.create(Registries.ITEM,LFC.id("penguin_food"));
    private String spawnType;

    static void register()
    {
        var key=ResourceKey.<EntityType<?>>create(Registries.ENTITY_TYPE,LFC.id("penguin"));
        TYPE=Registry.register(BuiltInRegistries.ENTITY_TYPE,key,EntityType.Builder.of(MarinePenguin::new,MobCategory.CREATURE).sized(.3f,.6f).clientTrackingRange(10).build(key));
        FabricDefaultAttributeRegistry.register(TYPE,Mob.createMobAttributes().add(Attributes.MAX_HEALTH,8).add(Attributes.MOVEMENT_SPEED,1).add(Attributes.ATTACK_DAMAGE,2).add(Attributes.TEMPT_RANGE,10).add(Attributes.STEP_HEIGHT,1));
        LFC.item("spawn_egg/penguin",p->new SpawnEggItem(p.spawns(TYPE)));
    }
    MarinePenguin(EntityType<? extends MarinePenguin> type,Level level){super(type,level);}

    @Override boolean isFood(ItemStack stack){return stack.is(FOOD);}
    @Override boolean armored(){return false;}
    @Override public AgeableMob getBreedOffspring(ServerLevel level,AgeableMob mate){return TYPE.create(level,EntitySpawnReason.BREEDING);}
    @Override protected void addAdditionalSaveData(ValueOutput out)
    {super.addAdditionalSaveData(out);if(spawnType!=null)out.putString("neoforge:spawn_type",spawnType);}
    @Override protected void readAdditionalSaveData(ValueInput in)
    {super.readAdditionalSaveData(in);spawnType=in.getString("neoforge:spawn_type").orElse(null);}

    private SoundEvent sound(String event){return BuiltInRegistries.SOUND_EVENT.getValue(LFC.id("entity.penguin."+event));}
    @Override public int getAmbientSoundInterval(){return 80;}
    @Override protected SoundEvent getAmbientSound(){return sound("ambient");}
    @Override protected SoundEvent getHurtSound(DamageSource damage){return sound("hurt");}
    @Override protected SoundEvent getDeathSound(){return sound("death");}
    @Override protected SoundEvent getSwimSound(){return SoundEvents.GENERIC_SWIM;}
    @Override protected void playStepSound(BlockPos pos,BlockState state){playSound(sound("step"),.15f,1);}
    @Override public void playAmbientSound(){if(!isInWater())super.playAmbientSound();}
}

/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.entity.animal.fish.Salmon;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

final class FreshwaterFishes
{
    static final String[] NAMES = {"bluegill", "crappie", "lake_trout", "largemouth_bass", "rainbow_trout", "salmon", "smallmouth_bass", "northern_pike", "burbot", "arctic_char", "muksun", "tilapia", "spotted_gudgeon", "peacock_bass", "pacu", "red_piranha"};
    static final Map<String, EntityType<Fish>> TYPES = new LinkedHashMap<>();
    private static final Map<EntityType<?>, Item> BUCKETS = new LinkedHashMap<>();
    private static final Map<EntityType<?>, Sounds> SOUNDS = new LinkedHashMap<>();
    private static final TagKey<Block> IGNORED_PLANTS = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("tfc", "animal_ignored_plants"));

    private record Sounds(SoundEvent ambient, SoundEvent death, SoundEvent hurt, SoundEvent flop) {}

    static void register()
    {
        for (String name : NAMES)
        {
            Identifier id = Identifier.fromNamespaceAndPath("tfc", name);
            ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id);
            float width = name.equals("bluegill") ? 0.5f : 0.7f;
            float height = name.equals("bluegill") ? 0.3f : 0.4f;
            EntityType<Fish> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
                EntityType.Builder.of(Fish::new, MobCategory.WATER_AMBIENT).sized(width, height).clientTrackingRange(4).build(key));
            TYPES.put(name, type);
            FabricDefaultAttributeRegistry.register(type, AbstractFish.createAttributes());
            BUCKETS.put(type, LFC.item("bucket/" + name,
                properties -> new MobBucketItem(type, Fluids.WATER, SoundEvents.BUCKET_EMPTY_FISH,
                    properties.craftRemainder(Items.BUCKET).stacksTo(1))));
            SOUNDS.put(type, name.equals("salmon") ? new Sounds(SoundEvents.SALMON_AMBIENT,SoundEvents.SALMON_DEATH,SoundEvents.SALMON_HURT,SoundEvents.SALMON_FLOP)
                : new Sounds(sound(name, "ambient"), sound(name, "death"), sound(name, "hurt"), sound(name, "flop")));
            LFC.item("spawn_egg/"+name,p->new net.minecraft.world.item.SpawnEggItem(p.spawns(type)));
        }
        AquaticExtras.register();
    }

    private static SoundEvent sound(String name, String action)
    {
        Identifier id = Identifier.fromNamespaceAndPath("tfc", "entity." + name + "." + action);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    static final class Fish extends Salmon
    {
        private String spawnType;

        @Override
        protected void readAdditionalSaveData(ValueInput input)
        {
            super.readAdditionalSaveData(input);
            spawnType = input.getString("neoforge:spawn_type").orElse(null);
        }

        @Override
        protected void addAdditionalSaveData(ValueOutput output)
        {
            super.addAdditionalSaveData(output);
            if (spawnType != null) output.putString("neoforge:spawn_type", spawnType);
        }

        Fish(EntityType<? extends Salmon> type, Level level)
        {
            super(type, level);
            moveControl = new FishMovement<>(this);
        }

        @Override
        protected EntityDimensions getDefaultDimensions(Pose pose)
        {
            // TFC fish use the registered species dimensions, not salmon variants.
            return getType().getDimensions();
        }

        @Override
        public boolean canBePickedUpWithBucket(ItemStack stack)
        { return stack.getItem() instanceof net.minecraft.world.item.BucketItem bucket && bucket.getContent()==Fluids.WATER; }

        @Override
        public ItemStack getBucketItemStack()
        {
            return new ItemStack(BUCKETS.get(getType()));
        }

        @Override
        protected SoundEvent getAmbientSound() { return SOUNDS.get(getType()).ambient(); }
        @Override
        protected SoundEvent getDeathSound() { return SOUNDS.get(getType()).death(); }
        @Override
        protected SoundEvent getHurtSound(DamageSource source) { return SOUNDS.get(getType()).hurt(); }
        @Override
        protected SoundEvent getFlopSound() { return SOUNDS.get(getType()).flop(); }

        @Override
        public void playAmbientSound()
        {
            if (isInWater()) super.playAmbientSound();
        }

        @Override
        protected void registerGoals()
        {
            super.registerGoals();
            goalSelector.addGoal(1, new FishingHookGoal(this));
            goalSelector.removeAllGoals(goal -> goal instanceof net.minecraft.world.entity.ai.goal.AvoidEntityGoal<?>);
            goalSelector.addGoal(2,new net.minecraft.world.entity.ai.goal.AvoidEntityGoal<>(this,net.minecraft.world.entity.player.Player.class,8f,5d,5.4d,
                player -> player.isInWater() || !player.isSteppingCarefully() && player.getDeltaMovement().length()>=0.01));
        }

        @Override
        protected float getBlockSpeedFactor()
        {
            return level().getBlockState(blockPosition()).is(IGNORED_PLANTS) ? 1.0f : super.getBlockSpeedFactor();
        }
    }

    static final class FishMovement<T extends net.minecraft.world.entity.Mob> extends MoveControl<T>
    {
        private final T fish;

        FishMovement(T fish)
        {
            super(fish);
            this.fish = fish;
        }

        @Override
        public void tick()
        {
            if (fish.isEyeInFluid(FluidTags.WATER)) fish.setDeltaMovement(fish.getDeltaMovement().add(0, 0.005, 0));
            if (operation == Operation.MOVE_TO && !fish.getNavigation().isDone())
            {
                float speed = (float) (speedModifier * fish.getAttributeValue(Attributes.MOVEMENT_SPEED));
                fish.setSpeed(Mth.lerp(0.125f, fish.getSpeed(), speed));
                double dx = wantedX - fish.getX(), dy = wantedY - fish.getY(), dz = wantedZ - fish.getZ();
                if (dy != 0)
                {
                    double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    fish.setDeltaMovement(fish.getDeltaMovement().add(fish.getSpeed() * dx / length * 0.03,
                        fish.getSpeed() * dy / length * 0.1, fish.getSpeed() * dz / length * 0.1));
                }
                if (dx != 0 || dz != 0)
                {
                    float angle = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
                    fish.setYRot(rotlerp(fish.getYRot(), angle, 90));
                    fish.yBodyRot = fish.getYRot();
                }
            }
            else fish.setSpeed(0);
        }
    }
}

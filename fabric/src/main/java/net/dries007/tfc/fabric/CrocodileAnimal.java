/* Adapted from TFC AmphibiousPredator and AmphibiousPredatorAi, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;

/** Nocturnal ambush predator that hunts from the water and sleeps ashore. */
final class CrocodileAnimal extends WildPredators
{
    static EntityType<CrocodileAnimal> TYPE;
    private static final TagKey<EntityType<?>> PREY = TagKey.create(Registries.ENTITY_TYPE, LFC.id("hunted_by_land_predators"));

    static void register()
    {
        var key = ResourceKey.<EntityType<?>>create(Registries.ENTITY_TYPE, LFC.id("crocodile"));
        TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.of(CrocodileAnimal::new, MobCategory.CREATURE).sized(1.8f, .8f).clientTrackingRange(10).build(key));
        FabricDefaultAttributeRegistry.register(TYPE, Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 40).add(Attributes.MOVEMENT_SPEED, .3f).add(Attributes.ATTACK_KNOCKBACK, 0)
            .add(Attributes.ATTACK_DAMAGE, 6).add(Attributes.KNOCKBACK_RESISTANCE, .9).add(Attributes.STEP_HEIGHT, 1));
        LFC.item("spawn_egg/crocodile", p -> new SpawnEggItem(p.spawns(TYPE)));
    }

    CrocodileAnimal(EntityType<? extends CrocodileAnimal> type, Level level)
    {
        super(type, level);
        setPathfindingMalus(PathType.WALKABLE, 0); setPathfindingMalus(PathType.WATER, 0);
        moveControl = new AmphibiousMoveControl(this, () -> false); lookControl = new SmoothSwimmingLookControl(this, 20);
    }
    @Override String soundName() { return "crocodile"; }
    @Override protected PathNavigation createNavigation(Level level) { return new AmphibiousPathNavigation(this, level); }
    @Override public boolean isPushedByFluid() { return false; }
    @Override public boolean checkSpawnObstruction(LevelReader level) { return level.isUnobstructed(this); }
    @Override protected void travelInWater(Vec3 input, double gravity, boolean falling, double oldY)
    {
        moveRelative(getSpeed(), input); move(MoverType.SELF, getDeltaMovement()); setDeltaMovement(getDeltaMovement().scale(.9));
    }
    @Override protected void registerGoals()
    {
        goalSelector.addGoal(1, new AvoidEntityGoal<>(this, LivingEntity.class, 16, 1.2, 1.2, e -> getHealth() < 5 && e == getLastHurtByMob()));
        goalSelector.addGoal(2, new FollowAdult());
        goalSelector.addGoal(3, new BearAttack());
        goalSelector.addGoal(4, new MarineAnimals.FindWater(this) { @Override public boolean canUse() { return !isSleeping() && !restHours() && super.canUse(); } });
        goalSelector.addGoal(5, new ReturnHome());
        goalSelector.addGoal(6, new RandomSwimmingGoal(this, 1, 40) { @Override public boolean canUse() { return isInWater() && !isSleeping() && super.canUse(); } });
        goalSelector.addGoal(6, new RandomStrollGoal(this, 1) { @Override public boolean canUse() { return !isInWater() && !isSleeping() && super.canUse(); } });
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8) { @Override public boolean canUse() { return !isSleeping() && super.canUse(); } });
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false, (prey, server) -> canHunt()));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false, (prey, server) -> canHunt() && !prey.isInWater() && prey.getType().builtInRegistryHolder().is(PREY)));
    }
    @Override public void tick()
    {
        super.tick();
        if (!level().isClientSide() && getTarget() != null) getNavigation().setSpeedModifier(isInWater() ? 1.6 : 1);
    }
}

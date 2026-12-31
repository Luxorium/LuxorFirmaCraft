/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;
import net.dries007.tfc.fabric.common.component.size.Size;
import net.dries007.tfc.fabric.common.component.size.Weight;
import net.dries007.tfc.fabric.config.SurvivalConfig;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

/** Upstream heavy-carry effects and movement restrictions. */
public final class SurvivalBurden
{
    private static Holder<MobEffect> overburdened, exhausted;
    public static void register()
    {
        overburdened = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, LFC.id("overburdened"),
            new Effect().addAttributeModifier(Attributes.MOVEMENT_SPEED, LFC.id("effect.move"), -7.5d, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        exhausted = BuiltInRegistries.MOB_EFFECT.getOrThrow(ResourceKey.create(Registries.MOB_EFFECT, LFC.id("exhausted")));
    }
    private static final class Effect extends MobEffect { Effect() { super(MobEffectCategory.HARMFUL, 0x263659); } }
    public static int count(Container inventory)
    {
        int count = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++)
        {
            ItemStack item = inventory.getItem(slot);
            if (item.isEmpty()) continue;
            var size = ItemSizeManager.get(item);
            if (size.getSize(item) == Size.HUGE && size.getWeight(item) == Weight.VERY_HEAVY && ++count == 2) return count;
        }
        return count;
    }
    public static void tick(ServerPlayer player)
    {
        if (player.getAbilities().invulnerable || !SurvivalConfig.get().enableOverburdening() || player.level().getGameTime() % 20 != 0) return;
        apply(player, count(player.getInventory()));
    }
    static void apply(ServerPlayer player, int count)
    {
        if (count == 1) player.addEffect(new MobEffectInstance(exhausted, 25, 0, false, false));
        else if (count >= 2) player.addEffect(new MobEffectInstance(overburdened, 25, 0, false, false));
    }
    static void applyAnimal(LivingEntity entity)
    {
        entity.addEffect(new MobEffectInstance(overburdened, 25, 0, false, true));
    }
    public static boolean isOverburdened(LivingEntity entity) { return overburdened != null && entity.hasEffect(overburdened); }
    public static void afterJump(LivingEntity entity)
    {
        if (isOverburdened(entity)) { entity.setDeltaMovement(0, 0, 0); entity.syncVelocity = false; }
    }
    public static float swimSpeed(LivingEntity entity, float speed) { return isOverburdened(entity) ? 0f : speed; }
    private SurvivalBurden() {}
}

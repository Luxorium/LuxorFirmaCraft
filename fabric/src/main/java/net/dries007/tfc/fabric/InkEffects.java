/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

final class InkEffects
{
    static Holder<MobEffect> INK, GLOW_INK;

    static void register()
    {
        INK = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, LFC.id("ink"), new Effect(0x483454));
        GLOW_INK = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, LFC.id("glow_ink"), new Effect(0x40ede7));
    }

    private static final class Effect extends MobEffect
    {
        private Effect(int color) { super(MobEffectCategory.HARMFUL, color); }
    }
}

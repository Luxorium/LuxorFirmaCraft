/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

final class JugSounds
{
    static final SoundEvent BLOW = SoundEvent.createVariableRangeEvent(LFC.id("item.jug.blow"));
    static final SoundEvent CERAMIC_BREAK = SoundEvent.createVariableRangeEvent(LFC.id("item.ceramic.break"));
    static void register()
    {
        Registry.register(BuiltInRegistries.SOUND_EVENT, LFC.id("item.jug.blow"), BLOW);
        Registry.register(BuiltInRegistries.SOUND_EVENT, LFC.id("item.ceramic.break"), CERAMIC_BREAK);
    }
    private JugSounds() {}
}

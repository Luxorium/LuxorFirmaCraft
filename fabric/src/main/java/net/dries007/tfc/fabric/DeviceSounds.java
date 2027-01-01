package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;

/** TFC plays device sounds at a slightly random volume and pitch. */
final class DeviceSounds
{
    static void play(Level level, BlockPos pos, SoundEvent sound)
    {
        level.playSound(null, pos, sound, SoundSource.BLOCKS, 1 + level.getRandom().nextFloat(), 1 + level.getRandom().nextFloat());
    }
    static void play(Level level, BlockPos pos, Identifier sound)
    {
        BuiltInRegistries.SOUND_EVENT.getOptional(sound).ifPresent(event -> play(level, pos, event));
    }
    static void vanilla(Level level, BlockPos pos, String sound) { play(level, pos, Identifier.withDefaultNamespace(sound)); }
    private DeviceSounds() {}
}

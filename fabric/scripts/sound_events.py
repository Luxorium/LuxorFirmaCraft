"""Adapt the upstream effect declarations and target block sound sets. No music assets."""
from pathlib import Path
import json
import re
import shutil
import sys


def generate(source, output):
    java = Path(source) / 'net/dries007/tfc'
    original = (java / 'client/TFCSounds.java').read_text()
    species = (java / 'common/entities/aquatic/Fish.java').read_text()
    fish = species.split('public enum Fish', 1)[1].split('{', 1)[1].split(';', 1)[0]
    # Vanilla supplies its own sound variants. Salmon uses vanilla events in Fish.makeSound.
    names = [name.strip().lower() for name in fish.split(',') if name.strip() != 'SALMON']
    if not names or not all(re.fullmatch(r'[a-z_]+', name) for name in names):
        raise ValueError('Review upstream Fish enum')
    aliases = original[original.index('    // Items'):original.index('    public static final EntityId PIG')]
    aliases += original[original.index('    public static final EntityId DOG'):original.index('    public static final Map<Fish')]
    aliases += '    public static final Map<String, FishId> FRESHWATER_FISHES = Map.ofEntries(\n'
    aliases += ',\n'.join(f'        Map.entry("{name}", registerFish("{name}"))' for name in names)
    aliases += '\n    );\n\n'
    aliases += original[original.index('    public static final Id ROOSTER_CRY'):original.index('    private static Id register(')]
    aliases = aliases.replace('final SoundType ', 'final ResourceKey<BlockSoundSet> ')
    group = original[original.index('    private static EntityId registerEntity(String'):original.index('    public record Id(')]
    records = original[original.index('    public record EntityId'):]
    dest = Path(output) / 'net/dries007/tfc/fabric/TFCSounds.java'
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_text(original[:original.index('package ')] + """package net.dries007.tfc.fabric;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.sounds.BlockSoundSet;

/** Source TFCSounds declarations with Fabric registration and data-driven block sound sets. */
public final class TFCSounds
{
    private static final Map<Identifier, Id> EVENTS = new LinkedHashMap<>();

""" + aliases.rstrip() + """

    private static Id register(String name)
    {
        final Identifier id = LFC.id(name);
        return EVENTS.computeIfAbsent(id, Id::new);
    }

    private static ResourceKey<BlockSoundSet> registerBlock(String name)
    {
        for (String part : new String[]{"break", "step", "place", "hit", "fall"})
            register("block." + name + "." + part);
        return ResourceKey.create(Registries.BLOCK_SOUND_SET, LFC.id(name));
    }

    // A few consumers register earlier to obtain their holders during initialization.
    static void registerRemaining()
    {
        for (Id event : EVENTS.values()) event.holder();
    }

    static Holder<SoundEvent> armor(String metal)
    {
        return EVENTS.get(LFC.id("item.armor.equip_" + metal)).holder();
    }

    public record Id(Identifier key) implements Supplier<SoundEvent>
    {
        public Holder.Reference<SoundEvent> holder()
        {
            return BuiltInRegistries.SOUND_EVENT.get(key).orElseGet(() ->
                Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, key, SoundEvent.createVariableRangeEvent(key)));
        }

        @Override public SoundEvent get() { return BuiltInRegistries.SOUND_EVENT.getValue(key); }

        public void play(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos)
        {
            level.playSound(null, pos, get(), net.minecraft.sounds.SoundSource.BLOCKS,
                1.0F + level.getRandom().nextFloat(), level.getRandom().nextFloat() + 0.7F + 0.3F);
        }

    }

""" + group.rstrip() + '\n\n' + records.rstrip() + '\n')


def assets(output):
    source = Path(__file__).resolve().parents[2] / 'src/main/resources/assets'
    dest = output / 'assets/tfc'
    effects = json.loads((source / 'tfc/sounds.json').read_text())
    vanilla = json.loads((source / 'minecraft/sounds.json').read_text())
    vanilla = {key: value for key, value in vanilla.items() if key.startswith('entity.')}
    imported = set()
    for key, entry in [*effects.items(), *vanilla.items()]:
        if key.startswith('music.'):
            raise ValueError(f'Unexpected music event in sound effects: {key}')
        for sound in entry['sounds']:
            if isinstance(sound, dict) and sound.get('type') == 'event':
                continue
            key = sound if isinstance(sound, str) else sound['name']
            if not key.startswith('tfc:') or key in imported:
                continue
            if not key.startswith(('tfc:block/', 'tfc:entity/', 'tfc:item/', 'tfc:random/')) or '..' in key:
                raise ValueError(f'Unrecognized sound effect source: {key}')
            path = Path('sounds', key[4:] + '.ogg')
            (dest / path).parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(source / 'tfc' / path, dest / path)
            imported.add(key)
    # The game no longer ships the howl that TFC used. See make_howl.py.
    effects['entity.tfc_wolf.howl'] = {'subtitle': 'subtitles.entity.tfc.tfc_wolf.howl', 'sounds': ['tfc:entity/wolf/howl1', 'tfc:entity/wolf/howl2']}
    for namespace, definitions in [('tfc', effects), ('minecraft', vanilla)]:
        target = output / 'assets' / namespace / 'sounds.json'
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(json.dumps(definitions, separators=(',', ':')) + '\n')
    groups = output / 'data/tfc/block_sound_set'
    groups.mkdir(parents=True, exist_ok=True)
    for name in ('charcoal', 'peat', 'thatch', 'thin'):
        data = {suffix + '_sound': 'tfc:block.' + name + '.' + suffix
                for suffix in ('break', 'step', 'place', 'hit', 'fall')}
        if any(id[4:] not in effects for id in data.values()):
            raise ValueError(f'Incomplete upstream sound set: {name}')
        (groups / (name + '.json')).write_text(json.dumps(data, separators=(',', ':')) + '\n')
    print(f'{len(effects)} TFC sound definitions, {len(imported)} distinct effect files and {len(vanilla)} vanilla fish events')


if __name__ == '__main__':
    generate(*sys.argv[1:])

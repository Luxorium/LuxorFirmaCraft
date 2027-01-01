"""Adapt TFC's feature types, so that data packs and other mods can use them under the same names.

Both the built-in terrain and data packs resolve features through the live registries.
The adapted code comes from TFC. The support classes live in the Fabric features package.
"""
import re
import sys
from pathlib import Path

PACKAGE = 'net.dries007.tfc.fabric.features'
SKIP = {'TFCFeatures', 'package-info', 'ErosionFeature', 'CoralHelpers', 'TFCCoralClawFeature', 'TFCCoralMushroomFeature', 'TFCCoralTreeFeature'}
# Vanilla classes that moved or that the features package replaces.
LOCAL = {'Feature', 'FeaturePlaceContext', 'ConfiguredFeature', 'FeatureConfiguration', 'NoneFeatureConfiguration', 'BlockStateConfiguration',
         'SimpleBlockConfiguration', 'RandomPatchConfiguration', 'SimpleRandomFeatureConfiguration', 'SpringConfiguration', 'CoralTreeFeature',
         'CoralMushroomFeature', 'CoralClawFeature', 'MethodsReturnNonnullByDefault', 'FieldsAreNonnullByDefault', 'ParametersAreNonnullByDefault'}
KEEP = {  # Parts of the port that already hold the same TFC class.
    'net.dries007.tfc.world.noise.': 'net.dries007.tfc.fabric.world.noise.',
    'net.dries007.tfc.world.biome.BiomeNoise': 'net.dries007.tfc.fabric.world.biome.BiomeNoise',
    'net.dries007.tfc.world.chunkdata.ForestType': 'net.dries007.tfc.fabric.world.chunkdata.ForestType',
    'net.dries007.tfc.world.placement.ClimatePlacement': 'net.dries007.tfc.fabric.world.placement.ClimatePlacement',
    'net.dries007.tfc.world.Seed': 'net.dries007.tfc.fabric.world.Seed',
    'net.dries007.tfc.mixin.accessor.StructureTemplateAccessor': 'net.dries007.tfc.fabric.mixin.StructureTemplateAccessor',
    'net.dries007.tfc.common.blocks.wood.BranchDirection': 'net.dries007.tfc.common.blocks.wood.BranchDirection',
}
MOVED = {
    'net.minecraft.resources.ResourceLocation': 'net.minecraft.resources.Identifier',
    'net.minecraft.Util': 'net.minecraft.util.Util',
    'net.minecraft.world.level.levelgen.WorldGenerationContext': 'net.minecraft.world.level.levelgen.VerticalAnchor',
}


def adapt(text, name):
    text = re.sub(r'^package .*;', f'package {PACKAGE};', text, flags=re.M)
    lines = []
    for line in text.split('\n'):
        match = re.match(r'import (static )?([\w.]+?)(\.\*)?;', line)
        if match:
            target = match[2]
            if target.endswith('SeasonalPlantBlock') or target.endswith('BlockStateProperties') and 'dries007' in target: continue
            if target.endswith(('OverworldClimateModel', 'TFCChunkGenerator', 'TFCChunkGenerator.SEA_LEVEL_Y')) and match[1]:
                line = 'import static net.dries007.tfc.fabric.world.biome.BiomeNoise.SEA_LEVEL_Y;'
                lines.append(line)
                continue
            simple = target.rsplit('.', 1)[-1]
            if target in MOVED: line = line.replace(target, MOVED[target])
            elif simple in LOCAL or target.startswith('net.neoforged'): continue
            elif target.startswith('net.dries007'):
                for old, new in KEEP.items():
                    if target.startswith(old):
                        line = line.replace(old, new)
                        break
                else:
                    if not match[1]: continue
                    line = f'import static {PACKAGE}.{target.split(".")[-2]}.{simple};'
        lines.append(line)
    text = '\n'.join(lines)
    for old, new in (('ResourceLocation', 'Identifier'), ('getMinBuildHeight()', 'getMinY()'), ('getMaxBuildHeight() - 1', 'getMaxY()'),
                     ('getMaxBuildHeight()', 'getMaxY()'), ('@MethodsReturnNonnullByDefault\n', ''), ('@FieldsAreNonnullByDefault\n', ''),
                     ('@ParametersAreNonnullByDefault\n', '')):
        text = text.replace(old, new)
    text = re.sub(r'\bWorldGenerationContext\b', 'VerticalAnchor.Context', text)
    text = re.sub(r'\bSEA_LEVEL\b', 'SEA_LEVEL_Y', text)
    text = re.sub(r'(?<!\.)TFCChunkGenerator\.SEA_LEVEL_Y', 'net.dries007.tfc.fabric.world.biome.BiomeNoise.SEA_LEVEL_Y', text)
    text = patch(properties(text), name)
    for simple, full in (('WorldTypes', 'net.dries007.tfc.fabric.WorldTypes'), ('Block', 'net.minecraft.world.level.block.Block'), ('BlockStateProperties', 'net.minecraft.world.level.block.state.properties.BlockStateProperties')):
        if f'import {full};' not in text and re.search(r'(?<![\w."])' + simple + r'\b', text):
            text = text.replace('\nimport ', f'\nimport {full};\nimport ', 1)
    return text


# TFC's own block classes do not exist here. Their properties are found by name, which also admits blocks from other mods.
def properties(text):
    for call, rewrite in ((r'(\w+)\.setValue\(', 'Support.with({0}, '), (r'Helpers\.setProperty\((\w+), ', 'Support.with({0}, ')):
        start = 0
        while match := re.compile(call + r'(\w+)\.(\w+), ').search(text, start):
            start = match.end()
            target, owner, prop = match.groups()
            if not (owner.endswith('Block') or owner == 'TFCBlockStateProperties') or owner in VANILLA_BLOCKS: continue
            name = {'COUNT_1_3': 'count'}.get(prop, prop.lower())
            text = text[:match.start()] + rewrite.format(target) + f'"{name}", ' + text[match.end():]
            start = match.start()
    text = re.sub(r'RockSpikeBlock\.Part\.(\w+)', lambda m: f'"{m[1].lower()}"', text)
    text = re.sub(r'Support\.with\((\w+), "fluid", RockSpikeBlock\.FLUID\.keyFor\(([\w.()]+?)\)\)\)', r'FluidHelpers.fillWithFluid(\1, \2))', text)
    text = re.sub(r'b -> b instanceof (\w+) t \? t : null, "Must be a " \+ (\w+)\.class\.getSimpleName\(\)', r'b -> WorldTypes.is\1(b) ? b : null, "Must be a \2"', text)
    text = re.sub(r'BlockConfig<\w+Block>', 'BlockConfig<Block>', text)
    text = re.sub(r'([\w.()]+\.block\(\))\.placeTwoHalves\((.+), 2(, context\.random\(\))?\);', r'WorldTypes.placeTwoHalves(\1, \2, 2, context.random());', text)
    text = re.sub(r'Creeping(Water)?PlantBlock\.updateStateFromSides', 'WorldTypes.creep', text)
    text = re.sub(r'(\w+)\.canSurvive\((\w+), level, cursor\)', r'\2.canSurvive(level, cursor)', text)
    for old, new in (('TFCFluids.SALT_WATER.getSource()', 'WorldTypes.SALT_WATER'), ('TFCBlocks.SALT_WATER.get()', 'WorldTypes.saltWater()'),
                     ('TFCBlocks.GROUNDCOVER.get(GroundcoverBlockType.GUANO).get()', 'WorldTypes.block("groundcover/guano")'),
                     ('Tags.Blocks.STONES', 'TFCTags.Blocks.STONES'), ('Tags.Blocks.GRAVELS', 'TFCTags.Blocks.GRAVELS'),
                     ('ConfiguredFeature<?, ?>', VANILLA), ('ConfiguredFeature.', VANILLA + '.'), ('final RockData ', 'final ChunkData '),
                     ('context.chunkGenerator() instanceof TFCChunkGenerator generator', 'WorldTypes.isTfc(context.chunkGenerator())'),
                     ('generator.settings().grassDensity()', 'WorldTypes.grassDensity(level)'),
                     ('getUnsafe', 'getUnsafe')):
        text = text.replace(old, new)
    # Modern sin/cos round the lookup index differently. A one-unit skew changes a pipe's ore rolls.
    for function in ('sin', 'cos'):
        text = text.replace(f'Mth.{function}(', f'net.dries007.tfc.fabric.LegacyWorldgenMath.{function}(')
    text = text.replace('Mth.clamp(', 'Math.clamp(').replace('manager.getOrCreate(', 'WorldTypes.template(manager, ')
    text = re.sub(r'new VerticalAnchor\.Context\(', 'VerticalAnchor.Context.from(', text)
    text = re.sub(r'(\w+)\.isSame\((.+?)\)(?= &&|;)', r'FluidHelpers.same(\1, \2)', text)
    text = re.sub(r'(\w+\.value\(\))\.placeWithBiomeCheck\((.+), (context\.origin\(\)|pos)\)', lambda m: f'Support.placeWithBiomeCheck({m[1]}, {m[2]}, {m[3]})', text)
    # Flowing and still water are one fluid now. TFC only fills blocks from still fluids.
    text = re.sub(r'(fillWithFluid\(.+, \S+\.getFluidState\(\w*\))\.getType\(\)\)', r'\1)', text)
    return re.sub(r'TFCBlocks\.(\w+)\.get\(\)', lambda m: f'WorldTypes.block("{m[1].lower()}")', text)


VANILLA = 'net.minecraft.world.level.levelgen.feature.Feature'
VANILLA_BLOCKS = {'BambooStalkBlock', 'VineBlock', 'GrowingPlantHeadBlock', 'PipeBlock'}


def replace(text, *pairs):
    for old, new in pairs:
        if old not in text: raise ValueError('TFC changed: ' + old)
        text = text.replace(old, new)
    return text


def patch(text, name):
    return replace(text, *PATCHES.get(name, ()))


PATCHES = {
    'FissureFeature': [('.isEmpty())\n                {\n                    return;', '.isAir())\n                {\n                    return;')],
    'FloodFillLakeFeature': [('if (stateDown.getBlock() instanceof IGrassBlock)', 'if (WorldTypes.dirt(stateDown.getBlock()) != null)'),
                             ('((IGrassBlock) stateDown.getBlock()).getDirt()', 'WorldTypes.dirt(stateDown.getBlock())'),
                             ('!(state.getBlock() instanceof ILeavesBlock)', '!WorldTypes.isLeaves(state)')],
    'IfThenConfig': [('Stream<net.minecraft.world.level.levelgen.feature.Feature> getFeatures()', 'Stream<Holder<net.minecraft.world.level.levelgen.feature.Feature>> features()'),
                     ('getFeatures(), this.ifFeature', 'getFeatures(), this.thenFeature')],
    'SpringFeature': [('        final ChunkGeneratorExtension extension = (ChunkGeneratorExtension) context.chunkGenerator();\n        final RockLayerSettings rockSettings = extension.rockLayerSettings();\n', ''),
                      ('rockSettings.getHardened(', 'WorldTypes.hardened(level, ')],
    'CaveSpikesFeature': [('        final RockLayerSettings rockSettings = ((ChunkGeneratorExtension) context.chunkGenerator()).rockLayerSettings();\n', ''),
                          ('WorldTypes.block("river_water")', 'WorldTypes.block("fluid/river_water")'), ('rockSettings.getRock(', 'WorldTypes.rock(level, '), (' && wallRock.isRawOrHardened(wallState)', '')],
    'TidePoolFeature': [('withinManhattan', 'withinBoxByManhattanDistance')],
    'IceCaveFeature': [('''        final OverworldClimateModel model = OverworldClimateModel.getIfPresent(level);
        if (model == null)
''', '''        if (!WorldTypes.isTfc(context.chunkGenerator()))
'''), ('model.getAverageMonthlyTemperature(mutablePos.getZ(), mutablePos.getY(), chunkData.getAverageSeaLevelTemp(mutablePos), 1, true)',
      'WorldTypes.averageMonthlyTemperature(level, mutablePos.getZ(), mutablePos.getY(), chunkData.getAverageSeaLevelTemp(mutablePos))')],
    'BananaFeature': [('banana.setValue(STAGE, stage).setValue(LIFECYCLE, Lifecycle.HEALTHY)', 'Support.with(Support.with(banana, "stage", stage), "lifecycle", "healthy")')],
    'BlockWithFluidFeature': [('getState(context.random(), pos)', 'getState(level, context.random(), pos)')],
    'BranchingCactusFeature': [('context.config().block().growRecursively(context.level(), context.origin(), context.config().block().defaultBlockState(), 8)',
                                'WorldTypes.growCactus(context.config().block(), context.level(), context.origin(), 8)')],
    'FruitTreeFeature': [('level.getBlockEntity(mutablePos, TFCBlockEntities.TICK_COUNTING_PLANT.get()).ifPresent(entity -> entity.increaseCounter(ICalendar.CALENDAR_TICKS_IN_DAY * 300))',
                          'WorldTypes.ageFruitTree(level, mutablePos)')],
    'GiantKelpFeature': [('context.config().block().generatePlant(level, pos, context.random(), 8, fluidAt.getType(), seaLevel)', 'WorldTypes.growKelp(level, pos, context.random(), seaLevel)')],
    'SpreadingBushFeature': [('SpreadingBushBlock block', 'Block block'),
                             ('block.getCane().defaultBlockState().setValue(SpreadingCaneBlock.FACING, offset)', 'Support.with(WorldTypes.cane(block).defaultBlockState(), "facing", offset)')],
    'SpreadingCropFeature': [('WildSpreadingCropBlock block', 'Block block'), ('''            setBlock(level, offsetPos, block.getFruit().defaultBlockState());
            if (level.getBlockEntity(offsetPos) instanceof DecayingBlockEntity decaying)
            {
                final ItemStack food = new ItemStack(block.getFruit());
                FoodCapability.applyTrait(food, FoodTraits.WILD);
                decaying.setStack(food);
            }
''', '''            WorldTypes.placeCropFruit(block, level, offsetPos);
'''), ('block.defaultBlockState().setValue(WildSpreadingCropBlock.PROPERTY_BY_DIRECTION.get(direction), true)', 'WorldTypes.connectCrop(block, direction)')],
    'TFCBambooFeature': [('''                                if (under instanceof IGrassBlock grass && grass.getDirt().getBlock() instanceof DirtBlock dirt)
                                {
                                    level.setBlock(cursor2, dirt.getRooted(), 2);
                                }
                                else if (under instanceof DirtBlock dirt)
                                {
                                    level.setBlock(cursor2, dirt.getRooted(), 2);
                                }
''', '''                                final BlockState rooted = WorldTypes.rooted(under.defaultBlockState());
                                if (rooted != null) level.setBlock(cursor2, rooted, 2);
''')],
    'TFCKelpFeature': [('fluid.getFluidType().isAir()', 'state.getFluidState().isEmpty()')],
    'ForestFeature': [('FallenLeavesBlock.MAX_LAYERS', 'BlockStateProperties.MAX_LEVEL_8'), ('Helpers.setProperty(log, BlockStateProperties.AXIS, axis.getAxis())', 'Support.with(log, "axis", axis.getAxis())'),
                      ('replaceState.getBlock() instanceof ILeavesBlock', 'WorldTypes.isLeaves(replaceState)'),
                      ('SolarCalculator.getInNorthernHemisphere(pos, level.getLevel())', 'WorldTypes.northern(level, pos.getZ())'),
                      ('configuredFeature.value().config()', '((Configured<?>) configuredFeature.value()).config()')],
    'KrummholzConfig': [('IntProvider.CODEC', 'net.minecraft.util.valueproviders.IntProviders.CODEC')],
    'TreeHelpers': [('TFCFluids.RIVER_WATER.get()', 'WorldTypes.RIVER_WATER'), ('transformedBlockInfos, template)', 'transformedBlockInfos)'),
                    ('TFCBlockStateProperties.BRANCH_DIRECTION', 'WorldTypes.BRANCH'), ('level.getLevel().getServer().getStructureManager()', 'level.getLevel().getStructureTemplateManager()')],
    'TrunkConfig': [('BlockState.CODEC', 'Codecs.BLOCK_STATE')],
    # The hot spring fallback samples a map by index. Preserve pack order so
    # identical seeds and packs give the same material across JVM restarts.
    'Codecs': [('Map<K, V> map = new HashMap<>();', 'Map<K, V> map = new LinkedHashMap<>();'),
               ('Map<V, List<K>> inverseMap = new HashMap<>();', 'Map<V, List<K>> inverseMap = new LinkedHashMap<>();'),
               ('del.delegate', 'NbtOps.INSTANCE'), ('return Identifier.CODEC.flatXmap(', 'return Identifier.CODEC.<R>flatXmap('), ('registry.get(id)', 'registry.getValue(id)'),
               ('registry.containsValue(value)', 'registry.getResourceKey(value).isPresent()'), ('        BlockState.CODEC\n', '        WorldTypes.stateCodec()\n')],
    'VeinFeature': [('pos.x ', 'pos.x() '), ('pos.z ', 'pos.z() ')],
    'VeinConfig': [('        Codec<TagKey<Biome>> codec = TagKey.hashedCodec(Registries.BIOME);\n', '')],
}


def registry(source):
    text = (source / 'world/feature/TFCFeatures.java').read_text()
    lines = re.findall(r'= register\("(\w+)", (\w+(?:\.\w+)?)::new, ([\w.]+)\);', text)
    if len(lines) != text.count('= register('): raise ValueError('Review TFCFeatures')
    body = []
    for key, factory, codec in lines:
        if key.startswith('coral_'): factory = f'c -> new Coral(c, "{key}")'
        elif key == 'erosion': factory = 'Erosion::new'
        else: factory += '::new'
        body.append(f'        Configured.register("{key}", {factory}, {codec});')
    body.append('        Configured.register("random_patch", RandomPatch::new, RandomPatchConfiguration.CODEC);')
    return f'package {PACKAGE};\n\n/** The same names as in TFC. */\npublic final class TFCFeatures\n{{\n    public static void register()\n    {{\n' \
        + '\n'.join(body) + '\n    }\n\n    private TFCFeatures() {}\n}\n'


def port_sources(upstream, output):
    source, out = Path(upstream) / 'net/dries007/tfc', Path(output) / PACKAGE.replace('.', '/')
    out.mkdir(parents=True, exist_ok=True)
    files = [f for f in sorted((source / 'world/feature').rglob('*.java')) if f.stem not in SKIP]
    files += [source / f'{name}.java' for name in ('world/Codecs', 'util/collections/IWeighted', 'util/collections/Weighted',
                                                 'world/stateprovider/SpecialRootPlacer')]
    for file in files: (out / file.name).write_text(adapt(file.read_text(), file.stem))
    (out / 'TFCFeatures.java').write_text(registry(source))


if __name__ == '__main__':
    port_sources(*sys.argv[1:])

"""Compile upstream data managers, codecs, lookup caches and the sync packet against Fabric."""
from pathlib import Path
import json
import re
import sys

DOMAINS = ('item_size', 'item_heat', 'fuel', 'fertilizer', 'climate_range', 'deposit',
           'food', 'item_damage_resistance', 'entity_damage_resistance', 'knapping_type',
           'fauna', 'support', 'lamp_fuel', 'fluid_heat', 'drinkable')


def port(upstream, target):
    src = Path(upstream) / 'net/dries007/tfc'
    dst = Path(target) / 'net/dries007/tfc/fabric'

    def load(name):
        return (src / (name + '.java')).read_text()

    def emit(name, code):
        path = dst / (name + '.java')
        path.parent.mkdir(parents=True, exist_ok=True)
        code = code.replace('net.dries007.tfc.', 'net.dries007.tfc.fabric.')
        code = code.replace('import net.dries007.tfc.fabric.util.Helpers;', 'import net.dries007.tfc.fabric.LFC;')
        code = code.replace('Helpers.identifier(', 'LFC.id(').replace('ResourceLocation', 'Identifier')
        path.write_text(code)

    manager = load('util/data/DataManager')
    manager = manager.replace('import com.google.gson.Gson;', '''import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.util.ExtraCodecs;''')
    manager = manager.replace('import net.dries007.tfc.util.SelfTests;', '')
    manager = manager.replace('extends SimpleJsonResourceReloadListener', 'extends SimpleJsonResourceReloadListener<JsonElement>')
    manager = manager.replace('private static final Gson GSON = new Gson();', '''private SharedState reloadState;

    @Override
    public void prepareSharedState(SharedState state)
    {
        reloadState = state;
    }''')
    manager = manager.replace('super(GSON, domain.getNamespace() + "/" + domain.getPath());',
                              'super(ExtraCodecs.JSON, FileToIdConverter.json(domain.getNamespace() + "/" + domain.getPath()));')
    manager = manager.replace('getRegistryLookup()', 'reloadState.get(ResourceLoader.REGISTRY_LOOKUP_KEY)')
    manager = manager.replace('        for (Map.Entry<ResourceLocation, JsonElement>', '        reloadState = null;\n        for (Map.Entry<ResourceLocation, JsonElement>')
    manager = manager.replace('                SelfTests.reportExternalError();\n', '')
    manager = manager.replace('private Map<ResourceLocation, T> byKey', 'private volatile Map<ResourceLocation, T> byKey')
    manager = manager.replace('private Optional<T> value;', 'private volatile Optional<T> value;')
    emit('util/data/DataManager', manager)

    packet = load('network/DataManagerSyncPacket')
    packet = packet.replace('PacketHandler.type("data_managers")', 'new Type<>(net.dries007.tfc.LFC.id("data_managers"))')
    packet = packet.replace('    void handle(boolean', '    public void handle(boolean')
    emit('network/DataManagerSyncPacket', packet)

    for name in ('util/data/Fuel', 'util/data/Deposit', 'util/climate/ClimateRange', 'common/recipes/IRecipePredicate'):
        emit(name, load(name))
    for name in ('common/component/food/Nutrient', 'common/component/food/FoodData', 'util/data/ItemDamageResistance'):
        emit(name, load(name))
    food = load('common/component/food/FoodDefinition')
    emit('common/component/food/FoodDefinition', re.sub('    public static final FoodDefinition DEFAULT = .*;\n', '', food))
    emit('util/PhysicalDamage', load('util/PhysicalDamage').replace(' implements PhysicalDamageType.Multiplier', ''))
    entities = load('util/data/EntityDamageResistance')
    emit('util/data/EntityDamageResistance', entities.replace('Helpers.isEntity(entity, resist.entity)',
                                                           'entity.getType().builtInRegistryHolder().is(resist.entity)'))
    knapping = load('util/data/KnappingType')
    knapping = knapping.replace('import net.neoforged.neoforge.common.crafting.SizedIngredient;',
                                'import net.minecraft.world.item.ItemStackTemplate;')
    knapping = knapping.replace('import net.dries007.tfc.network.StreamCodecs;\n', '')
    knapping = knapping.replace('StreamCodecs.composite(', 'StreamCodec.composite(')
    knapping = knapping.replace('ItemStack icon', 'ItemStackTemplate icon').replace('ItemStack jeiIconItem', 'ItemStackTemplate jeiIconItem')
    knapping = knapping.replace('ItemStack.CODEC', 'ItemStackTemplate.CODEC').replace('ItemStack.STREAM_CODEC', 'ItemStackTemplate.STREAM_CODEC')
    emit('util/data/KnappingType', knapping)
    fertilizer = load('util/data/Fertilizer').replace('import net.dries007.tfc.common.blockentities.FarmlandBlockEntity;\n', '')
    # NutrientType still belongs to the unported farmland block entity.
    emit('util/data/Fertilizer', fertilizer[:fertilizer.index('    public float getNutrient')].rstrip() + '\n}\n')
    heat = load('common/component/heat/HeatDefinition')
    emit('common/component/heat/HeatDefinition', re.sub('    public static final HeatDefinition DEFAULT = .*;\n', '', heat))
    cache = load('util/collections/IndirectHashCollection')
    # Use the direct cache path until recipe registration is migrated.
    cache = cache[:cache.index('    /**\n     * Creates a new {@link IndirectHashCollection} that is backed from the given recipe type')] + cache[cache.index('    /**\n     * Adds a cache'):]
    cache = cache[:cache.index('    record RecipeCache')].rstrip() + '\n}\n'
    cache = re.sub(r'^import .*\.(?:BiMap|HashBiMap|ResourceLocation|Recipe|RecipeHolder|RecipeType|RecipeHelpers);\n', '', cache, flags=re.M)
    cache = cache.replace('import net.minecraft.world.item.crafting.RecipeManager;\n', '')
    cache = cache.replace('reloadAllCaches(RecipeManager manager)', 'reloadAllCaches()')
    cache = cache.replace('reload(RecipeManager manager)', 'reload()').replace('c.reload(manager)', 'c.reload()')
    cache = cache.replace('private final Map<K, Collection<R>> indirectResultMap;' , 'private volatile Map<K, Collection<R>> indirectResultMap;')
    cache = cache.replace('indirectResultMap.clear();\n        values', 'final Map<K, Collection<R>> next = new HashMap<>();\n        values')
    cache = cache.replace('indirectResultMap.computeIfAbsent', 'next.computeIfAbsent').replace('        });\n    }\n\n    public void clear()', '        });\n        indirectResultMap = next;\n    }\n\n    public void clear()')
    cache = cache.replace('indirectResultMap.clear();', 'indirectResultMap = Map.of();')
    emit('util/collections/IndirectHashCollection', cache)

    helpers = load('common/recipes/RecipeHelpers')
    methods = re.findall(r'^    public static [^\n]+ (?:getRecipe|itemKeys|stream)\((?:Ingredient|IndirectHashCollection|Collection)[^\n]*\n    \{.*?^    }', helpers, re.M | re.S)
    if len(methods) != 5:
        raise ValueError('Upstream recipe helper signatures changed')
    subset = helpers[:helpers.index('package ')] + '''package net.dries007.tfc.common.recipes;

import java.util.Collection;
import java.util.function.BiPredicate;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.dries007.tfc.util.collections.IndirectHashCollection;

public final class RecipeHelpers
{
''' + '\n\n'.join(methods) + '\n}\n'
    emit('common/recipes/RecipeHelpers', subset.replace('Arrays.stream(ingredient.getItems()).map(ItemStack::getItem)', 'ingredient.items().map(Holder::value)'))

    block = load('common/recipes/ingredients/BlockIngredient')
    block = block.replace('import net.dries007.tfc.network.StreamCodecs;', 'import net.minecraft.core.registries.BuiltInRegistries;')
    block = block.replace('import net.dries007.tfc.world.Codecs;', 'import net.minecraft.core.Holder;')
    block = block.replace('import net.dries007.tfc.util.Helpers;', '')
    block = block.replace('StreamCodecs.BLOCK', 'ByteBufCodecs.registry(Registries.BLOCK)').replace('Codecs.BLOCK', 'BuiltInRegistries.BLOCK.byNameCodec()')
    block = block.replace('Helpers.isBlock(block, t)', 'block.builtInRegistryHolder().is(t)')
    block = block.replace('Helpers::allBlocks', 'tag -> BuiltInRegistries.BLOCK.get(tag).stream().flatMap(set -> set.stream()).map(Holder::value)')
    emit('common/recipes/ingredients/BlockIngredient', block)
    emit('util/data/Support', load('util/data/Support'))

    # The placement codec is also used for the fauna data pack. The actual
    # placement modifier requires TFC chunk data before it can be registered.
    climate = load('world/placement/ClimatePlacement')
    climate = climate[:climate.index('    @Override')].rstrip() + '\n}\n'
    climate = re.sub(r'^import (?:net\.minecraft\..*|net\.dries007\.tfc\.(?!world\.chunkdata\.ForestType).*);\n', '', climate, flags=re.M)
    climate = climate.replace(' extends PlacementModifier', '').replace('Codecs.NON_NEGATIVE_INT', 'Codec.intRange(0, Integer.MAX_VALUE)')
    emit('world/placement/ClimatePlacement', climate)
    for name in ('world/chunkdata/ForestType', 'common/entities/Fauna', 'util/calendar/Month', 'util/calendar/Season'):
        code = load(name).replace('StringRepresentable.fromEnum(', 'StringRepresentable.fromValues(')
        code = code.replace('Helpers.getEnumTranslationKey(this)', '"tfc.enum.month." + serializedName')
        code = code.replace('Helpers.getEnumTranslationKey(this, "season")', '"tfc.enum.season." + serializedName')
        emit(name, code)

    # Store unresolved fluids by their actual resource id. Late binding keeps
    # the thermal definitions usable in vessels before world fluids exist.
    fluid = load('util/data/FluidHeat')
    fluid = re.sub(r'^import .*?(?:FluidStack|IHeat|Codecs|\.Fluid);\n', lambda m: m[0] if 'ByteBufCodecs' in m[0] else '', fluid, flags=re.M)
    fluid = fluid.replace('Codecs.FLUID.', 'ResourceLocation.CODEC.').replace('ByteBufCodecs.registry(Registries.FLUID)', 'ResourceLocation.STREAM_CODEC')
    fluid = fluid.replace('Fluid fluid', 'ResourceLocation fluid').replace('FluidStack fluid', 'ResourceLocation fluid').replace('fluid.getFluid()', 'fluid')
    fluid = fluid.replace('Map<Fluid, FluidHeat>', 'Map<ResourceLocation, FluidHeat>').replace('IdentityHashMap', 'HashMap')
    fluid = fluid.replace('private static final Map<ResourceLocation, FluidHeat> BY_FLUID = new HashMap<>();',
                          'private static volatile Map<ResourceLocation, FluidHeat> BY_FLUID = Map.of();')
    fluid = fluid.replace('BY_FLUID.clear();', 'final Map<ResourceLocation, FluidHeat> next = new HashMap<>();')
    fluid = fluid.replace('BY_FLUID.put(heat.fluid(), heat);\n        }', 'next.put(heat.fluid(), heat);\n        }\n        BY_FLUID = Map.copyOf(next);')
    emit('util/data/FluidHeat', fluid)

    for name in ('Drinkable', 'LampFuel'):
        code = load('util/data/' + name)
        code = re.sub(r'^import net\.neoforged\..*;\n', '', code, flags=re.M)
        code = re.sub(r'^import net\.dries007\.tfc\.common\.(?:fluids|player)\..*;\n', '', code, flags=re.M)
        code = code.replace('import net.dries007.tfc.common.recipes.RecipeHelpers;', 'import net.dries007.tfc.Survival;')
        code = code.replace('new FluidStack(fluid, 1)', 'fluid')
        code = re.sub(r'RecipeHelpers.fluidKeys\((\w+.\w+)\)', r'\1.fluids()', code)
        if name == 'Drinkable':
            code = code[:code.index('    /**\n     * Attempt to drink')] + code[code.index('    public void onDrink'):]
            code = code.replace('assert !player.level().isClientSide;', 'if (!(player instanceof net.minecraft.server.level.ServerPlayer server)) return;')
            code = code.replace('        final IPlayerInfo info = IPlayerInfo.get(player);\n', '')
            code = code.replace('info.eat(food.mul(multiplier));', 'Survival.hydrate(server, food.water() * multiplier);')
        emit('util/data/' + name, code)

    effect = load('common/effect/ThirstEffect')
    effect = effect.replace('import net.dries007.tfc.common.player.IPlayerInfo;', 'import net.dries007.tfc.Survival;')
    effect = effect.replace('applyEffectTick(LivingEntity', 'applyEffectTick(net.minecraft.server.level.ServerLevel level, LivingEntity')
    effect = effect.replace('entity instanceof Player player', 'entity instanceof net.minecraft.server.level.ServerPlayer player')
    effect = effect.replace('            final IPlayerInfo info = IPlayerInfo.get(player);\n', '').replace('info.getThirst()', 'Survival.thirst(player)')
    effect = effect.replace('info.addThirst(', 'Survival.hydrate(player, ')
    emit('common/effect/ThirstEffect', effect)


def generate(output):
    src = Path(__file__).resolve().parents[2] / 'src/generated/resources/data/tfc/tfc'

    def write(path, obj):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(obj, separators=(',', ':')))

    def ingredient(raw, name):
        if isinstance(raw, dict) and raw.get('type') == 'neoforge:difference':
            return {'fabric:type': 'fabric:difference', 'base': ingredient(raw['base'], name + '_base'),
                    'subtracted': ingredient(raw['subtracted'], name + '_subtracted')}
        # Optional references let the same data become active as the remaining content is ported.
        values = [{'id': e['item'] if 'item' in e else '#' + e['tag'], 'required': False}
                  for e in (raw if isinstance(raw, list) else [raw])]
        write(output / 'data/tfc/tags/item/definitions' / (name + '.json'), {'values': values})
        return '#tfc:definitions/' + name

    count = 0
    for domain in DOMAINS:
        for path in sorted((src / domain).rglob('*.json')):
            rel = path.relative_to(src)
            data = json.loads(path.read_text())
            if domain == 'knapping_type':
                raw = data['input']
                data['input'] = {'ingredient': '#' + raw['tag'], 'count': raw['count']}
            if domain in ('support', 'lamp_fuel'):
                key = 'lamps' if domain == 'lamp_fuel' else 'ingredient'
                if isinstance(data[key], list):
                    tag = 'definitions/' + rel.with_suffix('').as_posix()
                    write(output / 'data/tfc/tags/block' / (tag + '.json'), {
                        'values': [{'id': entry, 'required': False} for entry in data[key]]})
                    data[key] = '#tfc:' + tag
            elif domain != 'drinkable' and 'ingredient' in data:
                data['ingredient'] = ingredient(data['ingredient'], rel.with_suffix('').as_posix())
            write(output / 'data/tfc/tfc' / rel, data)
            count += 1
    print(count, 'upstream definitions in', len(DOMAINS), 'reloadable data managers')


if __name__ == '__main__':
    port(*sys.argv[1:])

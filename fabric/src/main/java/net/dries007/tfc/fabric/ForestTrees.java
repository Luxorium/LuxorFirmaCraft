/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockRotProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import net.dries007.tfc.fabric.ForestPlacement.Entry;
import net.dries007.tfc.fabric.Vegetation.Climate;
import net.dries007.tfc.fabric.Vegetation.Site;
import net.dries007.tfc.fabric.world.chunkdata.ForestType;

final class ForestTrees
{
    private static final Map<String, JsonObject> TREES = new LinkedHashMap<>();
    private static final Map<String, List<Entry>> FORESTS = new LinkedHashMap<>();

    static void load(JsonObject data)
    {
        data.getAsJsonObject("trees").entrySet().forEach(tree -> TREES.put(tree.getKey(), tree.getValue().getAsJsonObject()));
        data.getAsJsonObject("forests").entrySet().forEach(forest -> {
            FORESTS.put(forest.getKey(), forest.getValue().getAsJsonArray().asList().stream().map(element -> {
                final JsonObject entry = element.getAsJsonObject();
                final String normal = entry.get("normal_tree").getAsString();
                return new Entry(Vegetation.climate(entry), normal, entry.get("dead_tree").getAsString(),
                    entry.has("old_growth_tree") ? entry.get("old_growth_tree").getAsString() : normal,
                    chance(entry, "old_growth_chance", 6), chance(entry, "spoiler_old_growth_chance", 200),
                    chance(entry, "dead_chance", 75), chance(entry, "fallen_tree_chance", 14));
            }).toList());
        });
    }

    private static int chance(JsonObject entry, String key, int fallback)
    {
        return entry.has(key) ? entry.get(key).getAsInt() : fallback;
    }

    private static Entry select(List<Entry> entries, Climate c, RandomSource random)
    {
        final List<Entry> valid = new ArrayList<>();
        for (Entry entry : entries)
        {
            if (entry.isValid(c.temperature(), c.groundwater(), c.variance(), c.y())) valid.add(entry);
        }
        valid.sort(Comparator.comparingDouble(e -> e.distanceFromMean(c.temperature(), c.groundwater(), c.variance(), c.y())));
        return ForestPlacement.choose(valid, c.type(), random);
    }

    static boolean place(String group, Site site, RandomSource random)
    {
        final List<Entry> entries = FORESTS.get(group);
        final ForestType type = site.env.forestType();
        if (entries == null || random.nextFloat() > type.getPerChunkChance()) return false;
        final int count = type.sampleTrees(random);
        final int bushes = type.sampleBushes(random);
        boolean placed = false;
        for (int i = 0; i < count; i++)
        {
            final BlockPos pos = site.sample(random);
            final Entry entry = select(entries, site.at(pos), random);
            if (entry == null) continue;
            final String key;
            if (type.isPrimary() && entry.oldGrowthChance() > 0 && random.nextInt(entry.oldGrowthChance()) == 0) key = entry.old();
            else if (entry.deadChance() > 0 && (random.nextInt(entry.deadChance()) == 0 || type.isDead())) key = entry.dead();
            else if (entry.spoilerOldGrowthChance() > 0 && random.nextInt(entry.spoilerOldGrowthChance()) == 0) key = entry.old();
            else key = entry.normal();
            placed |= placeTree(site.level, pos, random, TREES.get(key));
        }

        for (int i = 0; i < bushes; ++i)
        {
            final BlockPos pos = site.sample(random);
            if (!site.level.getBlockState(pos.below()).is(BlockTags.DIRT) || !site.level.isEmptyBlock(pos)) continue;
            final Entry entry = select(entries, site.at(pos), random);
            if (entry == null) continue;
            final String wood = entry.normal().substring("tfc:tree/".length());
            site.level.setBlock(pos, LFC.block("wood/wood/" + wood).defaultBlockState()
                .setValue(Wood.BRANCH, net.dries007.tfc.common.blocks.wood.BranchDirection.DOWN), 2);
            final BlockState leaves = LFC.block("wood/leaves/" + wood).defaultBlockState();
            for (var direction : net.minecraft.core.Direction.values())
            {
                final BlockPos other = pos.relative(direction);
                if (site.level.isEmptyBlock(other)) site.level.setBlock(other, Wood.bushLeaves(leaves), 2);
            }
            placed = true;
        }
        if (placed)
        {
            final int tries = type.sampleGroundcover(random);
            final Entry entry = select(entries, site.at(site.sample(random)), random);
            if (entry != null)
            {
                final BlockState twig = LFC.block("wood/twig/" + entry.normal().substring("tfc:tree/".length())).defaultBlockState();
                for (int i = 0; i < tries; ++i)
                    if (random.nextBoolean()) Geology.placeOnGround(site.level, site.sample(random), twig);
            }
        }
        return placed;
    }

    static void grow(String species, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (level.hasChunksAt(pos.offset(-16, 0, -16), pos.offset(16, 0, 16)))
            placeTree(level, pos, random, TREES.get("tfc:tree/" + species));
    }

    private static boolean placeTree(WorldGenLevel level, BlockPos pos, RandomSource random, JsonObject config)
    {
        if (config == null || !level.isInsideBuildHeight(pos.getY())) return false;
        final StructurePlaceSettings settings = TreeHelpers.getPlacementSettings(level, ChunkPos.containing(pos), random);
        final JsonObject placement = config.getAsJsonObject("placement");
        final int width = placement.get("width").getAsInt(), height = placement.get("height").getAsInt();
        final String ground = placement.has("ground_type") ? placement.get("ground_type").getAsString() : "normal";
        final boolean aquatic = !ground.equals("normal") && !ground.equals("sand");
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = (1 - width) / 2; x <= width / 2; x++)
        {
            for (int z = (1 - width) / 2; z <= width / 2; z++)
            {
                cursor.set(x, 0, z);
                TreeHelpers.transformMutable(cursor, settings.getMirror(), settings.getRotation());
                cursor.move(pos);
                final BlockState below = level.getBlockState(cursor.below());
                if (!below.is(BlockTags.DIRT) && !(ground.equals("sand") && below.is(BlockTags.SAND))
                    && !(aquatic && below.is(BlockTags.MINEABLE_WITH_SHOVEL))) return false;
                for (int y = 0; y < height; ++y)
                {
                    final BlockState state = level.getBlockState(cursor);
                    if (!state.isAir() && !state.is(BlockTags.SAPLINGS) && !(aquatic && state.is(Blocks.WATER))) return false;
                    cursor.move(0, 1, 0);
                }
            }
        }
        final StructureTemplateManager manager = level.getLevel().getStructureTemplateManager();
        final List<StructureTemplate> layers = new ArrayList<>();
        StructureTemplate overlay = null;
        if (config.has("structures"))
        {
            layers.add(pick(manager, random, config.getAsJsonArray("structures")));
        }
        else if (config.has("base"))
        {
            layers.add(manager.get(Identifier.parse(config.get("base").getAsString())).orElse(null));
            overlay = manager.get(Identifier.parse(config.get("overlay").getAsString())).orElse(null);
        }
        else
        {
            for (var node : config.getAsJsonArray("layers"))
            {
                final JsonObject layer = node.getAsJsonObject();
                final int count = random.nextIntBetweenInclusive(layer.get("min_count").getAsInt(), layer.get("max_count").getAsInt());
                for (int i = 0; i < count; i++) layers.add(pick(manager, random, layer.getAsJsonArray("templates")));
            }
        }
        if (layers.isEmpty() || layers.contains(null)) return false;
        int treeHeight = 0;
        for (StructureTemplate layer : layers) treeHeight += layer.getSize().getY();
        final JsonObject trunk = config.getAsJsonObject("trunk");
        if (pos.getY() + treeHeight + (trunk == null ? 0 : trunk.get("max_height").getAsInt()) > level.getMaxY() + 1) return false;
        if (level.getBlockState(pos).is(BlockTags.SAPLINGS)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        BlockPos start = pos;
        if (trunk != null)
        {
            final String name = trunk.getAsJsonObject("state").get("Name").getAsString().substring(4);
            final TreeHelpers.TrunkConfig cfg = new TreeHelpers.TrunkConfig(LFC.block(name).defaultBlockState(),
                trunk.get("min_height").getAsInt(), trunk.get("max_height").getAsInt(), trunk.get("wide").getAsBoolean());
            start = start.above(TreeHelpers.placeTrunk(level, start, random, settings, cfg));
        }
        for (StructureTemplate layer : layers)
        {
            TreeHelpers.placeTemplate(layer, settings, level, start.subtract(TreeHelpers.transformCenter(layer.getSize(), settings)));
            if (overlay != null)
            {
                settings.addProcessor(new BlockRotProcessor(config.has("overlay_integrity") ? config.get("overlay_integrity").getAsFloat() : 0.5f));
                TreeHelpers.placeTemplate(overlay, settings, level, start.subtract(TreeHelpers.transformCenter(overlay.getSize(), settings)));
            }
            start = start.above(layer.getSize().getY());
        }
        return true;
    }

    private static StructureTemplate pick(StructureTemplateManager manager, RandomSource random, JsonArray names)
    {
        return manager.get(Identifier.parse(names.get(random.nextInt(names.size())).getAsString())).orElse(null);
    }
}

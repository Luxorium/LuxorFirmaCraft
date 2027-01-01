/* Adapted from TFC LeavesBlockModel, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.MaterialBaker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Leaves turn sparse, fall, and bloom with the seasons of the climate they stand in. */
final class TreeSeasonClient
{
    enum Phase
    {
        DENSE("dense_leaves"), SPARSE("sparse_leaves"), BARE("bare"), BLOOMING("blooming");
        private final String folder;
        Phase(String folder) { this.folder = folder; }
    }

    record Tree(boolean conifer, float flowerOffset, int autumnIndex) {}

    static final Map<String, Tree> TREES = new HashMap<>();
    private static final Phase[] PHASES = Phase.values();
    private static final String FOLDER = "block/wood/leaves/";
    private static volatile Map<Block, Tree> leaves = Map.of();

    static void register()
    {
        final Map<Block, Tree> found = new HashMap<>();
        Geology.template("tree_seasons").entrySet().forEach(entry -> {
            final var data = entry.getValue().getAsJsonArray();
            final Tree tree = new Tree(data.get(0).getAsBoolean(), data.get(1).getAsFloat(), data.get(2).getAsInt());
            TREES.put(entry.getKey(), tree);
            found.put(LFC.block("wood/leaves/" + entry.getKey()), tree);
        });
        leaves = Map.copyOf(found);
        ModelLoadingPlugin.register(context -> {
            // Every state of one kind of leaves looks the same, so they share one baked model per resource reload.
            final Map<Block, BlockStateModel> baked = new ConcurrentHashMap<>();
            context.modifyBlockModelOnLoad().register((original, info) ->
                leaves.containsKey(info.state().getBlock()) ? new Root(original, baked) : original);
        });
    }

    private static boolean dynamic(Identifier id)
    {
        return id.getNamespace().equals("tfc") && id.getPath().startsWith(FOLDER) && id.getPath().endsWith("_dynamic");
    }

    private static Identifier part(Identifier id, Phase phase)
    {
        final String name = id.getPath().substring(FOLDER.length(), id.getPath().length() - "_dynamic".length());
        return id.withPath(FOLDER + phase.folder + "/" + name);
    }

    private record Root(BlockStateModel.UnbakedRoot source, Map<Block, BlockStateModel> baked) implements BlockStateModel.UnbakedRoot
    {
        @Override public void resolveDependencies(ResolvableModel.Resolver resolver)
        {
            source.resolveDependencies(id -> {
                resolver.markDependency(id);
                if (dynamic(id)) for (Phase phase : PHASES) resolver.markDependency(part(id, phase));
            });
        }

        @Override public BlockStateModel bake(BlockState state, ModelBaker baker)
        {
            final BlockStateModel ready = baked.get(state.getBlock());
            if (ready != null) return ready;
            final BlockStateModel[] models = new BlockStateModel[PHASES.length];
            for (Phase phase : PHASES) models[phase.ordinal()] = source.bake(state, new PhaseBaker(baker, phase));
            final BlockStateModel result = new Model(models);
            final BlockStateModel other = baked.putIfAbsent(state.getBlock(), result);
            return other == null ? result : other;
        }

        @Override public Object visualEqualityGroup(BlockState state) { return state.getBlock(); }
    }

    private record PhaseBaker(ModelBaker parent, Phase phase) implements ModelBaker
    {
        @Override public ResolvedModel getModel(Identifier id) { return parent.getModel(dynamic(id) ? part(id, phase) : id); }
        @Override public BlockStateModelPart missingBlockModelPart() { return parent.missingBlockModelPart(); }
        @Override public MaterialBaker materials() { return parent.materials(); }
        @Override public ModelBaker.Interner interner() { return parent.interner(); }
        @Override public <T> T compute(ModelBaker.SharedOperationKey<T> key) { return key.compute(this); }
    }

    private record Model(BlockStateModel[] models) implements BlockStateModel
    {
        private BlockStateModel at(BlockPos pos, BlockState state) { return models[phase(pos, state).ordinal()]; }
        @Override public void collectParts(RandomSource random, List<BlockStateModelPart> parts) { models[0].collectParts(random, parts); }
        @Override public Material.Baked particleMaterial() { return models[0].particleMaterial(); }
        @Override public int materialFlags() { return models[0].materialFlags(); }
        @Override public void emitQuads(QuadEmitter emitter, BlockAndTintGetter world, BlockPos pos, BlockState state,
            RandomSource random, Predicate<Direction> cull)
        {
            PlantSeasonClient.mark(pos);
            at(pos, state).emitQuads(emitter, world, pos, state, random, cull);
        }
        @Override public Object createGeometryKey(BlockAndTintGetter world, BlockPos pos, BlockState state, RandomSource random)
        { return at(pos, state).createGeometryKey(world, pos, state, random); }
        @Override public Material.Baked particleMaterial(BlockAndTintGetter world, BlockPos pos, BlockState state)
        { return at(pos, state).particleMaterial(world, pos, state); }
        @Override public int materialFlags(BlockAndTintGetter world, BlockPos pos, BlockState state, RandomSource random)
        { return at(pos, state).materialFlags(world, pos, state, random); }
    }

    static Phase phase(BlockPos pos, BlockState state)
    {
        final Tree tree = leaves.get(state.getBlock());
        final PlantSeasonClient.Frame frame = PlantSeasonClient.frame();
        if (tree == null || frame == null || !Minecraft.getInstance().options.cutoutLeaves().get()) return Phase.DENSE;
        float annual = frame.temperature(), rain = frame.rainfall(), variance = frame.variance();
        final LegacyClimate local = WeatherClientClimate.localClimate(frame.level().getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4));
        if (local != null)
        {
            final float x = (pos.getX() & 15) / 16f, z = (pos.getZ() & 15) / 16f;
            annual = local.temperature().getValue(x, z);
            rain = local.rainfall().getValue(x, z);
            variance = local.rainfallVariance().getValue(x, z);
        }
        return phase(tree, pos, frame.year(), ForestPlacement.getInNorthernHemisphere(pos.getZ(), frame.scale()),
            SurvivalClimate.averageTemperature(63, annual), rain, variance);
    }

    /** The same season boundaries as the leaf colors in {@link PlantTintClient}. */
    static Phase phase(Tree tree, BlockPos pos, float year, boolean north, float temperature, float rain, float variance)
    {
        if ((temperature > 11.7f && temperature < 12.8f) || (variance > 0.38f && variance < 0.42f))
        {
            final int hash = PlantTintClient.hash(912381187503828153L, pos) & 127;
            temperature += (hash - 63) / 4000f;
            variance += (hash - 63) / 60_000f;
        }
        final float strength = Math.abs(variance);
        float x, offset = 0;
        boolean evergreen = false;
        if (temperature <= 12f)
        {
            x = 1.25f * Math.max(temperature, -20f) + 7.6f;
            if (!north) offset = 0.5f;
        }
        else
        {
            final float driest = rain * (1 - strength);
            if (strength > 0.4f && temperature > 12.5f && driest <= 120f)
            {
                if (variance < 0) offset = 0.5f;
                x = -0.2604f * (0.4f - strength) * (120f - driest) + 18.75f + 5.3f;
            }
            else
            {
                if (!north) offset = 0.5f;
                x = 24.05f;
                evergreen = true;
            }
        }
        final float curve = x * x * x / 4096 - x * x / 256;
        final int shift = PlantTintClient.hash(836494187578334123L, pos) & 127;
        final float time = (1 + year + offset + (shift - 63) / 4096f) % 1;
        final float autumnEnd = (curve + 10.5f) / 12f, springStart = 1f - autumnEnd, warm = autumnEnd - springStart;
        final float bloom = springStart + tree.flowerOffset * warm;
        if (time > bloom && time < bloom + Math.min(0.167f * warm, 0.125f)) return Phase.BLOOMING;
        if (evergreen || tree.conifer) return Phase.DENSE;
        if (time > autumnEnd) return Phase.BARE;
        final float autumnMiddle = 0.5f * (autumnEnd + (curve + 8.5f) / 12f);
        if (time > autumnMiddle) return Phase.SPARSE;
        if (time > 1f - autumnMiddle) return Phase.DENSE;
        return time > springStart ? Phase.SPARSE : Phase.BARE;
    }

    private TreeSeasonClient() {}
}

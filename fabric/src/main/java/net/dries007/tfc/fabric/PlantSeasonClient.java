/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.time.LocalDate;
import java.time.Month;
import net.minecraft.client.GraphicsPreset;
import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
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
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Re-bakes the original blockstate for each source seasonal model and selects it per position. */
final class PlantSeasonClient
{
    private static final String[] NAMES={"blooming","seeding","dying","dormant","sprouting","budding"};
    private static volatile Map<Block,PlantSeasonLogic.Parameters> plants=Map.of();
    private static volatile Set<Identifier> seasonalModels=Set.of();
    private static volatile Frame frame;
    private static final AtomicReference<Set<Long>> SECTIONS=new AtomicReference<>(ConcurrentHashMap.newKeySet());
    private static final ThreadLocal<SectionMark> LAST_SECTION=ThreadLocal.withInitial(SectionMark::new);
    private static final class SectionMark { Set<Long> set; long key=Long.MIN_VALUE; }
    record Frame(ClientLevel level, CalendarDate date, float scale, float noise, float year, int dayTime,
                 boolean north, float temperature, float instantTemperature, float rainfall, float variance, long slot) {}

    static void register()
    {
        final IdentityHashMap<Block,PlantSeasonLogic.Parameters> parsed=new IdentityHashMap<>();
        for (var e:Geology.template("plant_seasons").entrySet())
        {
            final JsonObject j=e.getValue().getAsJsonObject(); final var t=j.getAsJsonArray("timing"); final var h=j.getAsJsonArray("hours");
            final Block block=BuiltInRegistries.BLOCK.getValue(LFC.id(e.getKey()));
            if (block == null || block == net.minecraft.world.level.block.Blocks.AIR) continue;
            parsed.put(block,new PlantSeasonLogic.Parameters(j.get("wet").getAsBoolean(), t.get(0).getAsFloat(),t.get(1).getAsFloat(),
                t.get(2).getAsFloat(),t.get(3).getAsFloat(),t.get(4).getAsFloat(),t.get(5).getAsFloat(),h.get(0).getAsInt(),h.get(1).getAsInt()));
        }
        plants=Map.copyOf(parsed);
        final Set<Identifier> models=new java.util.HashSet<>();
        Geology.template("plant_season_models").getAsJsonArray("models").forEach(e -> models.add(Identifier.parse(e.getAsString())));
        seasonalModels=Set.copyOf(models);
        ModelLoadingPlugin.register(context -> context.modifyBlockModelOnLoad().register((original, info) -> {
            final Identifier id=BuiltInRegistries.BLOCK.getKey(info.state().getBlock());
            return id.getNamespace().equals("tfc") && id.getPath().startsWith("plant/") ? new Root(original) : original;
        }));
        ClientTickEvents.END_CLIENT_TICK.register(PlantSeasonClient::tick);
        TreeSeasonClient.register();
        PlantTintClient.register();
    }
    private static final String KRUMMHOLZ = "block/plant/krummholz_dynamic/";
    private static volatile boolean decorated;

    static boolean decorated(CalendarDate date, LocalDate today, boolean fancy)
    {
        int day = TFCConfig.CLIENT.inGameDateForXmas.get();
        return fancy && day != -2 && (date != null && date.month() == Month.DECEMBER && date.day() == day
            || today.getMonth() == Month.DECEMBER && today.getDayOfMonth() >= 24 && today.getDayOfMonth() <= 26);
    }

    private static boolean tree(Identifier id)
    {
        return id.getNamespace().equals(LFC.MOD_ID) && id.getPath().startsWith(KRUMMHOLZ);
    }

    private static Identifier decoratedModel(Identifier id)
    {
        return id.withPath("block/plant/xmas_tree/" + id.getPath().substring(KRUMMHOLZ.length()));
    }

    private static boolean seasonal(Identifier id)
    { return seasonalModels.contains(id); }
    private static Identifier phaseId(Identifier id,int phase) { return id.withPath(id.getPath()+"__season_"+NAMES[phase]); }

    private static final class Root implements BlockStateModel.UnbakedRoot
    {
        private final BlockStateModel.UnbakedRoot source; private boolean dynamic, krummholz;
        Root(BlockStateModel.UnbakedRoot source) { this.source=source; }
        @Override public void resolveDependencies(ResolvableModel.Resolver resolver)
        {
            source.resolveDependencies(id -> {
                resolver.markDependency(id);
                if (tree(id)) { krummholz = true; resolver.markDependency(decoratedModel(id)); }
                else if (seasonal(id)) { dynamic=true; for(int i=0;i<NAMES.length;i++) resolver.markDependency(phaseId(id,i)); }
            });
        }
        @Override public BlockStateModel bake(BlockState state, ModelBaker baker)
        {
            if (krummholz && !dynamic) return new SeasonalModel(new BlockStateModel[] {
                source.bake(state, baker), source.bake(state, new PhaseBaker(baker, -1))});
            if (!dynamic) return source.bake(state,baker);
            BlockStateModel[] phases=new BlockStateModel[NAMES.length];
            for(int i=0;i<phases.length;i++) phases[i]=source.bake(state,new PhaseBaker(baker,i));
            return new SeasonalModel(phases);
        }
        @Override public Object visualEqualityGroup(BlockState state) { return this; }
    }
    private record PhaseBaker(ModelBaker parent,int phase) implements ModelBaker
    {
        @Override public ResolvedModel getModel(Identifier id)
        {
            if (phase == -1) return parent.getModel(tree(id) ? decoratedModel(id) : id);
            return parent.getModel(seasonal(id) ? phaseId(id, phase) : id);
        }
        @Override public BlockStateModelPart missingBlockModelPart() { return parent.missingBlockModelPart(); }
        @Override public MaterialBaker materials() { return parent.materials(); }
        @Override public ModelBaker.Interner interner() { return parent.interner(); }
        @Override public <T> T compute(ModelBaker.SharedOperationKey<T> key) { return key.compute(this); }
    }
    private static final class SeasonalModel implements BlockStateModel
    {
        final BlockStateModel[] phases;
        SeasonalModel(BlockStateModel[] phases) { this.phases=phases; }
        @Override public void collectParts(RandomSource random,List<BlockStateModelPart> parts) { phases[0].collectParts(random,parts); }
        @Override public Material.Baked particleMaterial() { return phases[0].particleMaterial(); }
        @Override public int materialFlags() { return phases[0].materialFlags(); }
        @Override public void emitQuads(QuadEmitter emitter,BlockAndTintGetter world,BlockPos pos,BlockState state,
                                        RandomSource random,Predicate<Direction> cull)
        {
            mark(pos);
            phases[phase(pos,state)].emitQuads(emitter,world,pos,state,random,cull);
        }
        @Override public Object createGeometryKey(BlockAndTintGetter world,BlockPos pos,BlockState state,RandomSource random)
        { return phases[phase(pos,state)].createGeometryKey(world,pos,state,random); }
        @Override public Material.Baked particleMaterial(BlockAndTintGetter world,BlockPos pos,BlockState state)
        { return phases[phase(pos,state)].particleMaterial(world,pos,state); }
        @Override public int materialFlags(BlockAndTintGetter world,BlockPos pos,BlockState state,RandomSource random)
        { return phases[phase(pos,state)].materialFlags(world,pos,state,random); }
    }
    static int phase(BlockPos pos,BlockState state)
    {
        if (state.getBlock() instanceof Krummholz) return decorated ? 1 : 0;
        final Frame f=frame; final PlantSeasonLogic.Parameters p=plants.get(state.getBlock());
        if(f==null || p==null) return 0;
        float temperature=f.temperature, variance=f.variance;
        final var chunk=f.level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        final LegacyClimate local=WeatherClientClimate.localClimate(chunk);
        if (local!=null)
        {
            final float x=(pos.getX()&15)/16f, z=(pos.getZ()&15)/16f;
            temperature=SurvivalClimate.averageTemperature(pos.getY(),local.temperature().getValue(x,z));
            variance=local.rainfallVariance().getValue(x,z);
        }
        return PlantSeasonLogic.phase(p,pos.getX(),pos.getZ(),temperature,variance,f.north,f.year,f.dayTime).ordinal();
    }
    static Frame frame() { return frame; }
    static boolean ready(ClientLevel level) { final Frame f=frame; return f != null && f.level == level; }
    static void mark(BlockPos pos)
    {
        final long section=SectionPos.asLong(pos); final Set<Long> set=SECTIONS.get(); final SectionMark m=LAST_SECTION.get();
        if (m.set!=set || m.key!=section) { set.add(section); m.set=set; m.key=section; }
    }
    private static void tick(Minecraft mc)
    {
        final var player=mc.player; final ClientLevel level=mc.level;
        if(player==null || level==null) { frame=null; SECTIONS.get().clear(); return; }
        final var date=CalendarSystem.clientDate(player).orElse(null);
        boolean next = decorated(date, LocalDate.now(), mc.options.graphicsPreset().get() != GraphicsPreset.FAST);
        boolean changed = next != decorated;
        decorated = next;
        final var climate=SurvivalClimate.snapshot(player).orElse(null);
        if(date==null || climate==null || !Float.isFinite(climate.hemisphereScale())
            || !Float.isFinite(climate.averageTemperature()) || !Float.isFinite(climate.rainfallVariance()))
        {
            final Frame old=frame; frame=null;
            if(old!=null || changed) for(long section:SECTIONS.getAndSet(ConcurrentHashMap.newKeySet()))
                level.setSectionDirtyWithNeighbors(SectionPos.x(section),SectionPos.y(section),SectionPos.z(section));
            return;
        }
        final float year=date.fractionOfYear(), scale=climate.hemisphereScale();
        final int z=player.blockPosition().getZ();
        final int time=WeatherClimateMath.sunBasedDayTime(z,scale,year,date.fractionOfDay());
        final long slot=Math.floorDiv(date.ticks(),CalendarDate.HOUR);
        final Frame old=frame;
        final WeatherClientClimate.Model weather=WeatherClientClimate.model(player);
        final long day=Math.floorDiv(date.ticks(),CalendarDate.DAY);
        final float noise=weather==null ? Float.NaN : day==weather.day() ? weather.dailyNoise() : day==weather.day()+1 ? weather.nextDailyNoise() : Float.NaN;
        frame=new Frame(level,date,scale,noise,year,time,ForestPlacement.getInNorthernHemisphere(z,scale),
            climate.averageTemperature(),climate.temperature(),climate.averageRainfall(),climate.rainfallVariance(),slot);
        if(!changed && old!=null && old.level==level && old.slot==slot && old.north==frame.north) return;
        for(long section:SECTIONS.getAndSet(ConcurrentHashMap.newKeySet()))
            level.setSectionDirtyWithNeighbors(SectionPos.x(section),SectionPos.y(section),SectionPos.z(section));
    }
    private PlantSeasonClient() {}
}

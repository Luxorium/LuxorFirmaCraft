/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Source climate-indexed plant colormaps, sampled from already synchronized chunk climate. */
final class PlantTintClient
{
    enum Kind { GRASS, TALL_GRASS, FOLIAGE, SEASONAL, WATER, SKY, FOG, WATER_FOG }
    private record Palettes(int[] grass,int[] tallGrass,int[] foliage,int[] fall,int[] water,int[] sky,int[] fog,int[] waterFog) {}
    private static volatile Palettes palettes;
    private static final BlockTintSource FALLBACK_GRASS=BlockTintSources.grass(), FALLBACK_FOLIAGE=BlockTintSources.foliage(), FALLBACK_WATER=BlockTintSources.water();
    private static final class Tint implements BlockTintSource
    {
        private final Kind kind; private final int autumnIndex;
        Tint(Kind kind) { this(kind,145); }
        Tint(Kind kind,int autumnIndex) { this.kind=kind; this.autumnIndex=autumnIndex; }
        @Override public int color(BlockState state)
        {
            Palettes p=palettes; return p==null || kind==Kind.WATER ? 0xffffffff : map(pick(p,kind),10f,250f);
        }
        @Override public int colorInWorld(BlockState state,BlockAndTintGetter level,BlockPos pos)
        {
            if(kind==Kind.WATER) return FALLBACK_WATER.colorInWorld(state,level,pos);
            PlantSeasonClient.mark(pos);
            Palettes p=palettes; PlantSeasonClient.Frame frame=PlantSeasonClient.frame();
            if(p==null || frame==null)
                return (kind==Kind.FOLIAGE || kind==Kind.SEASONAL ? FALLBACK_FOLIAGE : FALLBACK_GRASS).colorInWorld(state,level,pos);
            return climate(pos,p,frame);
        }
        int climate(BlockPos pos,Palettes p,PlantSeasonClient.Frame frame)
        {
            var chunk=frame.level().getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
            LegacyClimate local=WeatherClientClimate.localClimate(chunk);
            float annual=frame.temperature(), temperature=frame.instantTemperature(), rain=frame.rainfall(), variance=frame.variance(), water=rain;
            if(local!=null)
            {
                final float x=(pos.getX()&15)/16f,z=(pos.getZ()&15)/16f;
                annual=local.temperature().getValue(x,z); rain=local.rainfall().getValue(x,z); variance=local.rainfallVariance().getValue(x,z);
                water=Math.clamp(local.baseGroundwater().getValue(x,z)+SurvivalClimate.seasonalRainfall(rain,variance,frame.year()),0f,1000f);
                if(Float.isFinite(frame.noise())) temperature=WeatherClimateMath.temperatureNoise(pos,frame.date(),annual,frame.scale(),frame.noise());
            }
            if(kind==Kind.SEASONAL) return seasonal(p,pos,frame.year(),frame.scale(),annual,rain,variance,water,autumnIndex);
            return map(pick(p,kind),temperature,water);
        }
    }
    /** All water, in every mod which asks for its biome color, is colored by the climate at sea level, as in TFC. */
    private static final Tint WATER=new Tint(Kind.WATER);
    private static int water(net.minecraft.world.level.biome.Biome biome,double x,double z)
    {
        final Palettes p=palettes; final PlantSeasonClient.Frame frame=PlantSeasonClient.frame();
        if(p==null || frame==null) return biome.getWaterColor();
        final BlockPos pos=BlockPos.containing(x,net.dries007.tfc.fabric.world.biome.BiomeNoise.SEA_LEVEL_Y,z);
        PlantSeasonClient.mark(pos);
        return WATER.climate(pos,p,frame);
    }
    /** Snow covered krummholz keeps the plain snow color. */
    private record Snowy(BlockTintSource tint) implements BlockTintSource
    {
        @Override public int color(BlockState state) { return state.getValue(Krummholz.SNOWY) ? -1 : tint.color(state); }
        @Override public int colorInWorld(BlockState state,BlockAndTintGetter level,BlockPos pos)
        { return state.getValue(Krummholz.SNOWY) ? -1 : tint.colorInWorld(state,level,pos); }
        @Override public java.util.Set<net.minecraft.world.level.block.state.properties.Property<?>> relevantProperties() { return java.util.Set.of(Krummholz.SNOWY); }
    }
    /** Items have no climate, so they use the color of a mild one. */
    private record ItemTint(String kind) implements ItemTintSource
    {
        static final MapCodec<ItemTint> CODEC=Codec.STRING.fieldOf("kind").xmap(ItemTint::new,ItemTint::kind);
        @Override public int calculate(ItemStack stack,ClientLevel level,LivingEntity entity)
        { final Palettes p=palettes; return p==null ? -1 : 0xff000000|map(kind.equals("foliage") ? p.foliage() : p.grass(),10f,250f); }
        @Override public MapCodec<ItemTint> type() { return CODEC; }
    }
    /** The color of the sky or fog by the temperature and groundwater here, or 0 when the climate has not arrived. */
    static int air(net.minecraft.world.level.Level level,Kind kind,BlockPos pos)
    {
        final Palettes p=palettes; final PlantSeasonClient.Frame frame=PlantSeasonClient.frame();
        if(p==null || frame==null || frame.level()!=level) return 0;
        final LegacyClimate local=WeatherClientClimate.localClimate(frame.level().getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4));
        if(local==null) return 0;
        final float x=(pos.getX()&15)/16f,z=(pos.getZ()&15)/16f, annual=local.temperature().getValue(x,z);
        final float water=Math.clamp(local.baseGroundwater().getValue(x,z)+SurvivalClimate.seasonalRainfall(local.rainfall().getValue(x,z),local.rainfallVariance().getValue(x,z),frame.year()),0f,1000f);
        return map(pick(p,kind),Float.isFinite(frame.noise()) ? WeatherClimateMath.temperatureNoise(pos,frame.date(),annual,frame.scale(),frame.noise()) : frame.instantTemperature(),water);
    }
    static void register()
    {
        net.dries007.tfc.fabric.mixin.client.BiomeColorsAccessor.lfc$setWaterColor(PlantTintClient::water);
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override public net.minecraft.resources.Identifier getFabricId() { return LFC.id("plant_colormaps"); }
            @Override public void onResourceManagerReload(ResourceManager manager)
            {
                try { palettes=new Palettes(read(manager,"grass"),read(manager,"tall_grass"),read(manager,"foliage"),read(manager,"foliage_fall"),read(manager,"water"),read(manager,"sky"),read(manager,"fog"),read(manager,"water_fog")); }
                catch(IOException e) { palettes=null; LFC.LOGGER.warn("Unable to load TFC plant color maps",e); }
            }
        });
        final Map<Kind,List<Block>> blocks=new java.util.EnumMap<>(Kind.class);
        for(Kind kind:Kind.values()) blocks.put(kind,new ArrayList<>());
        Geology.template("plant_seasons").entrySet().forEach(e->{
            var node=e.getValue().getAsJsonObject().get("tint");
            if(node==null || node.isJsonNull()) return;
            Block block=BuiltInRegistries.BLOCK.getValue(LFC.id(e.getKey()));
            if(block!=null && block!=Blocks.AIR) blocks.get(Kind.valueOf(node.getAsString().toUpperCase(java.util.Locale.ROOT))).add(block);
        });
        for(String name:new String[]{"philodendron","moss","tree_fern"})
        {
            Block block=BuiltInRegistries.BLOCK.getOptional(LFC.id("plant/potted/"+name)).orElse(null);
            if(block!=null) blocks.get(Kind.GRASS).add(block);
        }
        TreeSeasonClient.TREES.forEach((name,tree)->{
            final BlockTintSource seasonal=new Tint(Kind.SEASONAL,tree.autumnIndex());
            BlockColorRegistry.register(List.of(tree.conifer() ? new Tint(Kind.FOLIAGE) : seasonal),LFC.block("wood/leaves/"+name));
            BlockColorRegistry.register(List.of(tree.conifer() ? BlockTintSources.constant(0xffcf7d13) : seasonal),LFC.block("wood/fallen_leaves/"+name));
            BuiltInRegistries.BLOCK.getOptional(LFC.id("plant/potted/"+name+"_krummholz")).ifPresent(block->BlockColorRegistry.register(List.of(seasonal),block));
            BuiltInRegistries.BLOCK.getOptional(LFC.id("plant/"+name+"_krummholz")).ifPresent(block->BlockColorRegistry.register(List.of(new Snowy(seasonal)),block));
        });
        for(Block block:BuiltInRegistries.BLOCK)
        {
            final var id=BuiltInRegistries.BLOCK.getKey(block);
            if(id.getNamespace().equals("tfc") && id.getPath().startsWith("wild_crop/")) blocks.get(Kind.GRASS).add(block);
        }
        Registry.register(BuiltInClientRegistries.ITEM_TINT_SOURCE_TYPE,LFC.id("plant"),ItemTint.CODEC);
        blocks.forEach((kind,items)->{
            if(items.isEmpty()) return;
            final BlockTintSource tint=new Tint(kind);
            BlockColorRegistry.register(kind==Kind.GRASS ? List.of(tint,tint) : List.of(tint),items.toArray(Block[]::new));
        });
    }
    private static int[] read(ResourceManager manager,String name) throws IOException
    {
        var resource=manager.getResource(LFC.id("textures/colormap/"+name+".png")).orElseThrow(()->new IOException("missing "+name+" colormap"));
        try(var stream=resource.open();NativeImage image=NativeImage.read(stream))
        {
            if(image.getWidth()!=256 || image.getHeight()!=256) throw new IOException("invalid "+name+" colormap dimensions");
            return image.getPixels();
        }
    }
    private static int[] pick(Palettes p,Kind kind)
    { return switch(kind) { case TALL_GRASS -> p.tallGrass(); case FOLIAGE,SEASONAL -> p.foliage(); case WATER -> p.water(); case SKY -> p.sky(); case FOG -> p.fog(); case WATER_FOG -> p.waterFog(); default -> p.grass(); }; }
    private static int map(int[] palette,float temperature,float groundwater)
    {
        int x=255-Math.clamp((int)((temperature+20f)*255f/50f),0,255);
        int y=255-Math.clamp((int)(groundwater*255f/500f),0,255);
        return palette[x|(y<<8)];
    }
    static int hash(long salt,BlockPos p)
    { long h=salt ^ ((long)p.getX()*501125321L) ^ ((long)p.getY()*1136930381L) ^ p.getZ(); return (int)(h*0x27d4eb2dL); }
    private static int green(Palettes p,float water)
    { int y=255-Math.clamp((int)(water*255f/500f),0,255); return p.foliage()[127|(y<<8)]; }
    private static int seasonal(Palettes p,BlockPos pos,float year,float scale,float annual,float rain,float variance,float water,int autumnIndex)
    {
        float temp=SurvivalClimate.averageTemperature(63,annual),rv=variance;
        if((temp>11.7f && temp<12.8f)||(rv>.38f && rv<.42f))
        {int hash=hash(912381187503828153L,pos)&127;temp+=(hash-63)/4000f;rv+=(hash-63)/60000f;}
        float abs=Math.abs(rv); if(temp>12f && abs<.4f) return green(p,water);
        float x,offset=0;
        if(temp<=12f) {x=1.25f*Math.max(temp,-20f)+7.6f;if(!ForestPlacement.getInNorthernHemisphere(pos.getZ(),scale)) offset=.5f;}
        else
        {
            float minRain=rain*(1-abs);
            if(abs>.4f && temp>12.5f && minRain<=120f)
            {if(rv<0)offset=.5f;x=-.2604f*(.4f-abs)*(120f-minRain)+18.75f+5.3f;}
            else return green(p,water);
        }
        int variation=hash(836494187578334123L,pos)&127;
        float t=(1f+year+offset+(variation-63)/4096f)%1f;
        float cube=x*x*x/4096f,square=x*x/256f;
        float start=(cube-square+8.5f)/12f,end=(cube-square+10.5f)/12f;
        if(t>end) return 0xff7c592b;
        if(t>start)
        {int j=Math.clamp((int)(255f*(t-start)/(end-start)+(hash(836494186029734123L,pos)&127)-63),0,255);return p.fall()[j|(autumnIndex<<8)];}
        float spring=1f-end;
        if(t>spring)
        {int j=Math.clamp((int)(255f*(t-spring)/(start-spring)),0,255);int y=255-Math.clamp((int)(water*255f/500f),0,255);return p.foliage()[j|(y<<8)];}
        return 0xff7c592b;
    }
    private PlantTintClient() {}
}

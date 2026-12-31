/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.dries007.tfc.fabric.world.Seed;
import net.dries007.tfc.fabric.world.biome.BiomeNoise;

final class OceanPlantWorldgen
{
    static boolean creeping(WorldGenLevel level,BlockPos origin,RandomSource random,JsonObject config)
    {
        final AquaticReef block=(AquaticReef)LFC.block(config.get("block").getAsString().substring(4));
        final int radius=config.get("radius").getAsInt(),height=config.get("height").getAsInt(), tideHeight=config.get("tide_height").getAsInt();
        final float integrity=config.get("integrity").getAsFloat();final var tide=BiomeNoise.shoreTideLevelNoise(Seed.of(level.getSeed()));
        final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();boolean result=false;
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)for(int y=0;y<height;y++)
        {
            if(x*x+z*z>=radius*radius || random.nextFloat()>=integrity)continue;
            pos.setWithOffset(origin,x,y,z);BlockState current=level.getBlockState(pos);
            if(!ForestTrees.worldgenReplaceable(current) || pos.getY()>tideHeight+tide.noise(pos.getX(),pos.getZ()))continue;
            BlockState state=block.withFaces(level,pos,block.defaultBlockState());if(!AquaticReef.hasFace(state))continue;
            var fluid=GroundFluidBlock.Content.of(current.getFluidState());
            if(fluid!=GroundFluidBlock.Content.EMPTY && fluid!=GroundFluidBlock.Content.SALT_WATER)continue;
            var property=state.getBlock().getStateDefinition().getProperty("fluid");
            state=set(state,property,fluid.getSerializedName());
            level.setBlock(pos,state.setValue(BlockStateProperties.OPEN,fluid==GroundFluidBlock.Content.SALT_WATER),2);result=true;
        }
        return result;
    }
    private static <T extends Comparable<T>> BlockState set(BlockState state,net.minecraft.world.level.block.state.properties.Property<T> p,String value)
    {return state.setValue(p,p.getValue(value).orElseThrow());}
}

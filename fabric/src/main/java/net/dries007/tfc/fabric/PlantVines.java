/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;

/** Source jungle vine with climate-gated random growth and source feature sampling. */
final class PlantVines extends VineBlock
{
    PlantVines(Properties p) { super(p.noCollision().noOcclusion().replaceable().strength(0).randomTicks().sound(BlockSoundSets.GRASS).pushReaction(PushReaction.POPPED)); }
    @Override protected void randomTick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
    { if(SurvivalClimate.temperature(level,pos)>0f) super.randomTick(state,level,pos,random); }

    static boolean generate(Vegetation.Site site,RandomSource random,JsonObject pass)
    {
        final var steps=pass.getAsJsonArray("placement");
        final int count=steps.get(0).getAsJsonObject().get("count").getAsInt();
        final var height=steps.get(2).getAsJsonObject().getAsJsonObject("height");
        final int min=height.getAsJsonObject("min_inclusive").get("absolute").getAsInt();
        final int max=height.getAsJsonObject("max_inclusive").get("absolute").getAsInt();
        final JsonObject climateJson=steps.get(4).getAsJsonObject(), wrapper=new JsonObject();wrapper.add("climate",climateJson);
        final var climate=Vegetation.climate(wrapper);final boolean fuzzy=climateJson.has("fuzzy") && climateJson.get("fuzzy").getAsBoolean();
        final WorldGenLevel level=site.level; final BlockState base=LFC.block("plant/jungle_vines").defaultBlockState();boolean result=false;
        for(int i=0;i<count;i++)
        {
            final BlockPos pos=site.origin.offset(random.nextInt(16),0,random.nextInt(16)).atY(random.nextIntBetweenInclusive(min,max));
            if(!ForestTrees.worldgenReplaceable(level.getBlockState(pos)) || !site.at(pos).allows(climate,fuzzy,random) || !level.isEmptyBlock(pos)) continue;
            for(Direction direction:Direction.Plane.HORIZONTAL)
            {
                if(!VineBlock.isAcceptableNeighbour(level,pos.relative(direction),direction)) continue;
                BlockState vine=base.setValue(VineBlock.getPropertyForFace(direction),true);level.setBlock(pos,vine,2);
                int length=random.nextInt(14);BlockPos.MutableBlockPos cursor=pos.mutable();
                for(int n=0;n<length;n++){cursor.move(Direction.DOWN);if(!level.isEmptyBlock(cursor)) break;level.setBlock(cursor,vine,2);}
                result=true;break;
            }
        }
        return result;
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Original per-feature column attempts, random order, and maximum mature age. */
final class PlantColumnWorldgen
{
    private static final TagKey<Block> GRASS = TagKey.create(Registries.BLOCK,LFC.id("grass_plantable_on"));
    private static int triangle(RandomSource random,int range) { return random.nextInt(range)-random.nextInt(range); }
    static boolean masked(Vegetation.Site site, RandomSource random, JsonObject pass)
    {
        final var placement = pass.getAsJsonArray("placement");
        final JsonObject maskConfig = placement.get(0).getAsJsonObject();
        final int min = maskConfig.getAsJsonObject("min_y").get("absolute").getAsInt();
        final int max = maskConfig.getAsJsonObject("max_y").get("absolute").getAsInt();
        final int rarity = placement.get(1).getAsJsonObject().get("chance").getAsInt();
        final JsonObject climateJson = placement.get(2).getAsJsonObject();
        final JsonObject wrapper = new JsonObject(); wrapper.add("climate", climateJson);
        final var climate = Vegetation.climate(wrapper);
        final boolean fuzzy = climateJson.has("fuzzy") && climateJson.get("fuzzy").getAsBoolean();
        final var chunk = site.level.getChunk(site.origin);
        final var mask = CaveMask.get(chunk);
        final int x = chunk.getPos().getMinBlockX(), z = chunk.getPos().getMinBlockZ();
        boolean result = false;
        for (int bit = mask.bits().nextSetBit(0); bit >= 0; bit = mask.bits().nextSetBit(bit + 1))
        {
            final int y = mask.minY() + (bit >> 8);
            if (y < min || y > max || random.nextFloat() >= 1f / rarity) continue;
            final BlockPos pos = new BlockPos(x + (bit & 15), y, z + ((bit >> 4) & 15));
            if (!site.at(pos).allows(climate, fuzzy, random)) continue;
            result |= place(site.level, pos, random, pass.getAsJsonObject("feature"));
        }
        return result;
    }
    static boolean dry(Vegetation.Site site, RandomSource random, JsonObject pass)
    {
        final var placement = pass.getAsJsonArray("placement");
        final var height = placement.get(0).getAsJsonObject().getAsJsonObject("height");
        final int min = height.getAsJsonObject("min_inclusive").get("absolute").getAsInt();
        final int max = height.getAsJsonObject("max_inclusive").get("absolute").getAsInt();
        final int y = random.nextIntBetweenInclusive(min, max);
        final int count = placement.get(1).getAsJsonObject().get("count").getAsInt();
        final JsonObject wrapper = new JsonObject();
        wrapper.add("climate", placement.get(3));
        final var climate = Vegetation.climate(wrapper);
        boolean result = false;
        for (int i = 0; i < count; i++)
        {
            final BlockPos pos = site.origin.offset(random.nextInt(16), 0, random.nextInt(16)).atY(y);
            if (!site.at(pos).allows(climate, false, random)) continue;
            final BlockState current = site.level.getBlockState(pos);
            if (!ForestTrees.worldgenReplaceable(current) || !current.getFluidState().isEmpty()) continue;
            result |= place(site.level, pos, random, pass.getAsJsonObject("feature"));
        }
        return result;
    }
    static boolean place(WorldGenLevel level, BlockPos origin, RandomSource random, JsonObject feature)
    {
        JsonObject c=feature.getAsJsonObject("config");
        BlockState body=LFC.block(c.get("body").getAsString().substring(4)).defaultBlockState();
        BlockState head=LFC.block(c.get("head").getAsString().substring(4)).defaultBlockState();
        int radius=c.get("radius").getAsInt(), min=c.get("min_height").getAsInt(), max=c.get("max_height").getAsInt();
        boolean down=feature.get("type").getAsString().equals("tfc:weeping_vines"), placed=false;
        BlockPos.MutableBlockPos cursor=new BlockPos.MutableBlockPos();
        for(int n=0;n<c.get("tries").getAsInt();n++)
        {
            if(down)
            {
                cursor.setWithOffset(origin,triangle(random,radius),triangle(random,4)+10,triangle(random,radius));
                BlockState above=level.getBlockState(cursor.above());
                if (!(above.is(BlockTags.LEAVES) || above.is(BlockTags.LOGS) || above.is(BlockTags.BASE_STONE_OVERWORLD)) || !level.isEmptyBlock(cursor)) continue;
                int height=random.nextInt(max-min)+min;
                for(int i=0;i<=height;i++)
                {
                    if(level.isEmptyBlock(cursor))
                    {
                        if(i==height || !level.isEmptyBlock(cursor.below()))
                        { level.setBlock(cursor,head.setValue(BlockStateProperties.AGE_25,17+random.nextInt(9)),2); break; }
                        level.setBlock(cursor,body,2);
                    }
                    cursor.move(Direction.DOWN);
                }
                placed=true;
            }
            else
            {
                cursor.setWithOffset(origin,triangle(random,radius),0,triangle(random,radius));
                if(!level.getBlockState(cursor.below()).is(GRASS) || !ForestTrees.worldgenReplaceable(level.getBlockState(cursor))) continue;
                int height=random.nextInt(max-min)+min;
                for(int i=1;i<=height;i++)
                {
                    if(ForestTrees.worldgenReplaceable(level.getBlockState(cursor)))
                    {
                        if(i==height || !level.isEmptyBlock(cursor.above()))
                        { level.setBlock(cursor,head.setValue(BlockStateProperties.AGE_25,17+random.nextInt(9)),2); break; }
                        level.setBlock(cursor,body,2);
                    }
                    cursor.move(Direction.UP);
                }
                placed=true;
            }
        }
        return placed;
    }
}

/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Random;
import net.minecraft.util.Mth;

/** The original plant model calendar, including climate and stable per-column variation. */
final class PlantSeasonLogic
{
    enum Phase { BLOOMING, SEEDING, DYING, DORMANT, SPROUTING, BUDDING }
    record Parameters(boolean wet, float offset, float blooming, float seeding, float dying,
                      float dormant, float sprouting, int startTime, int endTime) {}
    private static final ThreadLocal<Random> RANDOM = ThreadLocal.withInitial(Random::new);
    private static final long SALT = 836494186029734123L;

    static Phase phase(Parameters p, int x, int z, float temperature, float variance, boolean north, float year, int dayTime)
    {
        float scale, start = p.offset;
        if (p.wet)
        {
            scale = Mth.clampedMap(Math.abs(variance),0f,0.3f,0.5f,0.03f);
            start += variance < 0f ? 1f : 1.5f;
        }
        else
        {
            scale = Mth.clampedMap(temperature,16f,26f,0.03f,0.5f);
            start += north ? 1.5f : 1f;
        }
        long hash = SALT ^ ((long)x * 501125321L) ^ z;
        hash *= 0x27d4eb2dL;
        Random random=RANDOM.get(); random.setSeed((int)hash);
        start = (start + random.nextFloat(-scale,scale)) % 1f;
        return calendar(start,start+p.blooming,start+p.seeding,start+p.dying,start+p.dormant,start+p.sprouting,
            p.startTime,p.endTime,scale>0.25f,year,dayTime);
    }

    static Phase calendar(float start, float bloomEnd, float seedEnd, float dieEnd, float dormantEnd,
                          float sproutEnd, int startTime, int endTime, boolean nonDormant, float year, int dayTime)
    {
        final float adjusted = year < start ? year+1f : year;
        if (adjusted < bloomEnd) return dayPhase(startTime,endTime,dayTime);
        if (adjusted < seedEnd) return Phase.SEEDING;
        if (adjusted < dieEnd) return nonDormant ? Phase.BUDDING : Phase.DYING;
        if (adjusted < dormantEnd) return nonDormant ? dayPhase(startTime,endTime,dayTime) : Phase.DORMANT;
        if (adjusted < sproutEnd) return nonDormant ? Phase.SEEDING : Phase.SPROUTING;
        return Phase.BUDDING;
    }
    private static Phase dayPhase(int startTime,int endTime,int dayTime)
    {
        if (startTime!=endTime && ((endTime<dayTime && dayTime<startTime)
            || (startTime<endTime && (dayTime<startTime || endTime<dayTime)))) return Phase.BUDDING;
        return Phase.BLOOMING;
    }
    private PlantSeasonLogic() {}
}

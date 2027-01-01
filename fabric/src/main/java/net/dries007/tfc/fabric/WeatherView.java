/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/** Rain, snow, fog and sky colors where the player stands, as the original draws them. */
public final class WeatherView
{
    private static final TagKey<Block> SMOKES_IN_RAIN = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "smokes_in_rain"));
    private static final float RAIN_ANGLE = 20 * Mth.DEG_TO_RAD, SNOW_ANGLE = 30 * Mth.DEG_TO_RAD;
    private static float lastRain, rain, intensity, waterFog = 1;
    private static boolean managed;
    private static ClientLevel activeLevel;
    static void reset()
    {
        activeLevel = null; managed = false;
        lastRain = rain = intensity = 0; waterFog = 1;
        WeatherClientClimate.clearClientCache();
    }

    static void register()
    {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level != activeLevel)
            {
                reset(); activeLevel = client.level;
            }
            final WeatherClientClimate.Model model = client.level == null || client.player == null ? null : WeatherClientClimate.model(client.player);
            managed = model != null && model.managed();
            if (client.level == null) { lastRain = rain = intensity = 0; waterFog = 1; }
            if (!managed || client.isPaused()) return;
            final WeatherClientClimate.Local local = local(client.level, client.player.blockPosition());
            intensity = local == null ? 0 : local.intensity();
            lastRain = rain;
            rain = Math.clamp(rain + (intensity > 0 ? 0.01f : -0.01f), 0f, 1f);
        });
    }

    private static WeatherClientClimate.Local local(ClientLevel level, BlockPos pos)
    { return WeatherClientClimate.local(Minecraft.getInstance().player, level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4), pos); }

    public static boolean managed(Level level) { return managed && level == activeLevel && level == Minecraft.getInstance().level; }
    /** Rain fades in and out by where the player is, instead of everywhere at once. */
    public static float rainLevel(float partialTick) { return Mth.lerp(partialTick, lastRain, rain); }
    static float intensity() { return Math.max(0, intensity); }

    /** While rain fades, it keeps falling as rain or snow by temperature. */
    public static Biome.Precipitation falling(ClientLevel level, BlockPos pos, Biome.Precipitation original)
    {
        if (!managed(level)) return original;
        final WeatherClientClimate.Local local = local(level, pos);
        return local == null ? original : local.temperature() > 0 ? Biome.Precipitation.RAIN : Biome.Precipitation.SNOW;
    }

    /** Between half and one and a half times the chosen distance. */
    public static int radius(int chosen) { return managed ? Math.clamp(Math.round(chosen * (0.5f + intensity())), 1, 15) : chosen; }
    public static Identifier texture(Identifier original)
    {
        if (!managed) return original;
        return LFC.id("textures/environment/" + (original.getPath().contains("snow") ? "snow_" : "rain_") + Math.clamp(Mth.floor(intensity() * 4), 0, 3) + ".png");
    }
    public static float snowSpeed()
    { return managed ? Mth.clampedMap(wind().length(), 0, 0.7f, 1, 16) : 1; }
    /** How far the wind pushes a column of rain or snow over this height. */
    public static Vec2 slant(boolean snow, float height)
    {
        if (!managed) return Vec2.ZERO;
        final Vec2 wind = wind();
        final float limit = snow ? SNOW_ANGLE : RAIN_ANGLE;
        return new Vec2((float) Math.tan(Mth.clampedMap(wind.x, -0.4f, 0.4f, -limit, limit)) * height, (float) Math.tan(Mth.clampedMap(wind.y, -0.4f, 0.4f, -limit, limit)) * height);
    }
    private static Vec2 wind() { return Minecraft.getInstance().player == null ? Vec2.ZERO : WeatherClientClimate.wind(Minecraft.getInstance().player); }

    public static float splashes(float rainLevel) { return managed ? rainLevel * Mth.clampedMap(intensity(), 0, 0.3f, 0, 1) : rainLevel; }
    public static float volume(float volume) { return managed ? volume * rainLevel(1) * Mth.clampedMap(intensity(), 0, 0.4f, 0, 1) : volume; }
    public static boolean smokes(BlockState state)
    {
        return state.is(SMOKES_IN_RAIN) || state.is(LFC.block("firepit")) && state.getValue(BlockStateProperties.LIT)
            || state.getBlock() instanceof Forge && state.getValue(Forge.HEAT) > 0;
    }

    // Fog

    /** Some mornings are foggy where it rains enough. */
    static float fog(ClientLevel level, BlockPos pos)
    {
        final var player = Minecraft.getInstance().player;
        final CalendarDate date = !managed(level) || player == null ? null : CalendarSystem.clientDate(player).orElse(null);
        if (date == null) return 0;
        final float amount = WeatherClientClimate.fogOn(player, date.ticks() / CalendarDate.DAY);
        if (amount <= 0) return 0;
        final float hour = 24f * Math.floorMod(date.ticks(), CalendarDate.DAY) / CalendarDate.DAY;
        final float time = hour < 4 || hour >= 12 ? 0 : hour < 6 ? Mth.map(hour, 4, 6, 0, 1) : hour < 10 ? 1 : Mth.map(hour, 10, 12, 1, 0);
        final WeatherClientClimate.Local local = local(level, pos);
        if (local == null) return 0;
        final float eased = time < 0.5f ? 4 * time * time * time : 1 - (float) Math.pow(-2 * time + 2, 3) / 2;
        return eased * amount * Mth.clampedMap(local.rainfall(), 150, 300, 0, 1) * Mth.clampedMap(level.getBrightness(LightLayer.SKY, pos), 0f, 10f, 0f, 1f);
    }

    public static void airFog(FogData data, ClientLevel level, BlockPos pos, float renderDistance)
    {
        final float fog = fog(level, pos);
        if (fog <= 0) return;
        final float end = renderDistance * (1 - Math.min(0.86f, fog));
        data.environmentalStart = Math.min(data.environmentalStart, end - Math.clamp(renderDistance / 10f, 4f, 64f));
        data.environmentalEnd = Math.min(data.environmentalEnd, end);
    }

    /** Water is murkier in the dark. */
    public static void waterFog(FogData data, ClientLevel level, BlockPos pos)
    {
        final var player = Minecraft.getInstance().player;
        final float clear = level.getFluidState(pos).is(FluidTags.WATER) ? Mth.clampedMap(level.getRawBrightness(pos, 0), 0f, 15f, 0.6f, 1f) : 1;
        waterFog = clear == 1 || player != null && player.hasEffect(MobEffects.NIGHT_VISION) ? 1 : Mth.lerp(0.01f, waterFog, clear);
        data.environmentalEnd *= waterFog;
    }

    /** Biomes give one color for the sky and fog; the original uses the climate instead. */
    public static Object color(EnvironmentAttribute<?> attribute, Vec3 pos, Object original)
    {
        final PlantTintClient.Kind kind = attribute == EnvironmentAttributes.SKY_COLOR ? PlantTintClient.Kind.SKY
            : attribute == EnvironmentAttributes.FOG_COLOR ? PlantTintClient.Kind.FOG
            : attribute == EnvironmentAttributes.WATER_FOG_COLOR ? PlantTintClient.Kind.WATER_FOG : null;
        final Minecraft client = Minecraft.getInstance();
        if (kind == null || pos == null || !client.isSameThread() || client.level == null || !managed(client.level)) return original;
        final int color = PlantTintClient.air(client.level, kind, BlockPos.containing(pos));
        return color == 0 ? original : ARGB.vector3fFromRGB24(color & 0xffffff);
    }

    private WeatherView() {}
}

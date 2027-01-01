/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.math.Axis;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.MoonPhase;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.slf4j.LoggerFactory;

/** Drives the client's sky by the original sun, moon and star positions. */
public final class SkyClient
{
    /** Stars that share a color and brightness, drawn together. */
    public record StarGroup(GpuBuffer buffer, int indices, float red, float green, float blue, float alpha) {}

    private static boolean active;
    private static Solar.SkyPos sun, moon, stars;
    private static float moonAlpha = 1;
    private static List<StarGroup> groups;
    public static StarGroup drawing;

    static void register()
    {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener()
        {
            @Override public Identifier getFabricId() { return LFC.id("stars"); }
            @Override public void onResourceManagerReload(ResourceManager manager) { clearStars(); }
        });
    }

    // Discard the previous meshes on the render thread. Rebuild when the next sky needs them.
    public static void clearStars()
    {
        drawing = null;
        if (groups == null) return;
        for (StarGroup group : groups) group.buffer().close();
        groups = null;
    }

    public static boolean active() { return active; }
    static Solar.SkyPos sun() { return sun; }

    private static PlantSeasonClient.Frame frame(Level level)
    {
        final PlantSeasonClient.Frame frame = PlantSeasonClient.frame();
        return frame != null && frame.level() == level && level.dimension() == Level.OVERWORLD ? frame : null;
    }

    /** Replaces the daily clock behind the sky's color, light and stars with the sun's own time of day. */
    public static long dayTime(Holder<WorldClock> clock, long original)
    {
        final Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null || !clock.is(WorldClocks.OVERWORLD)) return original;
        final PlantSeasonClient.Frame frame = frame(client.level);
        final CalendarDate date = frame == null ? null : CalendarSystem.clientDate(client.player).orElse(null);
        return date == null ? original : WeatherClimateMath.sunBasedDayTime(client.player.getBlockZ(), frame.scale(), date.fractionOfYear(),
            Math.floorMod(date.ticks(), CalendarDate.DAY) / (float) CalendarDate.DAY);
    }

    public static void extract(ClientLevel level, float partialTick, net.minecraft.world.phys.Vec3 camera, SkyRenderState state)
    {
        active = false;
        final Minecraft client = Minecraft.getInstance();
        final PlantSeasonClient.Frame frame = client.player == null ? null : frame(level);
        final CalendarDate date = frame == null ? null : CalendarSystem.clientDate(client.player).orElse(null);
        if (date == null) return;
        final var clock = level.clockManager().getInstance(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD));
        final double ticks = date.ticks() + (clock.isPaused() ? 0 : clock.partialTick() + clock.rate() * partialTick);
        final double year = 12.0 * date.daysInMonth() * CalendarDate.DAY;
        final double fractionOfYear = Mth.positiveModulo(ticks, year) / year, fractionOfDay = Mth.positiveModulo(ticks, CalendarDate.DAY) / CalendarDate.DAY;
        sun = Solar.sun(camera.z, frame.scale(), fractionOfYear, fractionOfDay);
        moon = Solar.moon(camera.z, frame.scale(), ticks);
        stars = Solar.stars(camera.z, frame.scale(), fractionOfYear, fractionOfDay);
        moonAlpha = 0.2f + 0.8f * state.starBrightness;
        state.moonPhase = MoonPhase.values()[Solar.moonPhase(date.ticks())];
        active = true;
    }

    public static void rotateSun(com.mojang.blaze3d.vertex.PoseStack stack) { rotate(stack, sun); }
    public static void rotateMoon(com.mojang.blaze3d.vertex.PoseStack stack) { rotate(stack, moon); }
    public static float moonAlpha() { return active ? moonAlpha : 1; }
    private static void rotate(com.mojang.blaze3d.vertex.PoseStack stack, Solar.SkyPos pos)
    {
        stack.rotate(Axis.YP, pos.azimuth());
        stack.rotate(Axis.XN, pos.zenith());
    }
    public static void rotateStars(com.mojang.blaze3d.vertex.PoseStack stack)
    {
        stack.rotate(Axis.XN, stars.zenith());
        stack.rotate(Axis.YN, stars.azimuth());
    }
    /** Sunrise colors sit on the horizon below the sun. */
    public static void rotateSunrise(com.mojang.blaze3d.vertex.PoseStack stack) { stack.rotate(Axis.YP, sun.azimuth() + Mth.PI); }

    public static List<StarGroup> stars()
    {
        if (groups == null) groups = loadStars();
        return groups;
    }

    private static List<StarGroup> loadStars()
    {
        record Star(float zenith, float azimuth, float magnitude, float spin) {}
        final Map<Vector4f, List<Star>> sorted = new LinkedHashMap<>();
        final RandomSource random = RandomSource.create(42L);
        try (var reader = Minecraft.getInstance().getResourceManager().openAsReader(LFC.id("stars.json")))
        {
            for (var element : JsonParser.parseReader(reader).getAsJsonArray())
            {
                final var star = element.getAsJsonObject();
                final int color = star.get("c").getAsInt();
                final float magnitude = star.get("m").getAsFloat();
                final float alpha = Math.clamp((float) Math.pow(10, -0.25 * (magnitude - 2.5)), 0.15f, 1f);
                sorted.computeIfAbsent(new Vector4f(shade(color >> 16), shade(color >> 8), shade(color), Math.max(0.15f, Math.round(alpha * 8) / 8f)), key -> new ArrayList<>())
                    .add(new Star(star.get("z").getAsFloat(), star.get("a").getAsFloat(), magnitude, random.nextFloat() * Mth.TWO_PI));
            }
        }
        catch (java.io.IOException | RuntimeException e)
        {
            LoggerFactory.getLogger("tfc").error("Could not load stars", e);
            return List.of();
        }
        final List<StarGroup> result = new ArrayList<>();
        sorted.forEach((color, list) -> {
            try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(DefaultVertexFormat.POSITION.getVertexSize() * 4 * list.size()))
            {
                final BufferBuilder buffer = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION);
                for (Star star : list)
                {
                    final float size = Mth.clampedMap(star.magnitude(), -1, 4, 0.4f, 0.2f), sin = (float) Math.sin(star.zenith());
                    final Vector3f pos = new Vector3f(100f * sin * (float) Math.cos(star.azimuth()), 100f * (float) Math.cos(star.zenith()), -100f * sin * (float) Math.sin(star.azimuth()));
                    final Quaternionf turn = new Quaternionf().rotateTo(new Vector3f(0, 0, -1), pos).rotateZ(star.spin());
                    // The original adds each corner to the same moving vector.
                    buffer.addVertex(pos.add(new Vector3f(size, -size, 0).rotate(turn)));
                    buffer.addVertex(pos.add(new Vector3f(size, size, 0).rotate(turn)));
                    buffer.addVertex(pos.add(new Vector3f(-size, size, 0).rotate(turn)));
                    buffer.addVertex(pos.add(new Vector3f(-size, -size, 0).rotate(turn)));
                }
                try (var mesh = buffer.buildOrThrow())
                {
                    result.add(new StarGroup(RenderSystem.getDevice().createBuffer(() -> "TFC stars", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer()),
                        mesh.drawState().indexCount(), color.x, color.y, color.z, color.w));
                }
            }
        });
        return result;
    }

    private static float shade(int channel) { return Math.min(255, Math.round((channel & 255) / 32f) * 32) / 255f; }

    private SkyClient() {}
}

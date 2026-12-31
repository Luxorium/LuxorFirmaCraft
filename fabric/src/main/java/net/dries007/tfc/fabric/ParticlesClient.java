/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec2;

/** Original particle motion, colors and ambient effects. */
public final class ParticlesClient
{
    @FunctionalInterface private interface Factory { SingleQuadParticle create(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites, RandomSource random); }
    @FunctionalInterface private interface FluidFactory { Drip create(ClientLevel level, double x, double y, double z, Fluid fluid, SpriteSet sprites, RandomSource random); }

    static void register()
    {
        add(Particles.BUBBLE, (l, x, y, z, dx, dy, dz, s, r) -> new Bubble(l, x, y, z, dx, dy, dz, s, r, false));
        add(Particles.BUBBLE_COLUMN_UP, (l, x, y, z, dx, dy, dz, s, r) -> new Bubble(l, x, y, z, dx, dy, dz, s, r, true));
        add(Particles.BUBBLE_COLUMN_DOWN, (l, x, y, z, dx, dy, dz, s, r) -> new BubbleDown(l, x, y, z, s, r));
        add(Particles.WATER_FLOW, (l, x, y, z, dx, dy, dz, s, r) -> new WaterFlow(l, x, y, z, s, r));
        add(Particles.STEAM, (l, x, y, z, dx, dy, dz, s, r) -> new Steam(l, x, y, z, dx, dy, dz, s, r));
        glint(Particles.NITROGEN, 0x55FFFF); glint(Particles.PHOSPHORUS, 0xFFAA00); glint(Particles.POTASSIUM, 0xFF55FF);
        glint(Particles.COMPOST_READY, 0xAAAAAA); glint(Particles.COMPOST_ROTTEN, 0xAA0000);
        add(Particles.SLEEP, (l, x, y, z, dx, dy, dz, s, r) -> new Sleep(l, x, y, z, dx, dy, dz, s, r));
        add(Particles.LEAF, (l, x, y, z, dx, dy, dz, s, r) -> new Leaf(l, x, y, z, dx, dy, dz, s, r, true));
        add(Particles.FEATHER, (l, x, y, z, dx, dy, dz, s, r) -> new Leaf(l, x, y, z, dx, dy, dz, s, r, false));
        add(Particles.SNOWFLAKE, (l, x, y, z, dx, dy, dz, s, r) -> new Falling(l, x, y, z, s, r, null));
        add(Particles.WIND, (l, x, y, z, dx, dy, dz, s, r) -> new Wind(l, x, y, z, s, r));
        add(Particles.FLYING_SNOWFLAKE, (l, x, y, z, dx, dy, dz, s, r) -> new Wind(l, x, y, z, s, r));
        add(Particles.SPARK, (l, x, y, z, dx, dy, dz, s, r) -> new Spark(l, x, y, z, dx, dy, dz, s, r));
        Particles.BUTTERFLIES.values().forEach(type -> add(type, (l, x, y, z, dx, dy, dz, s, r) -> new Insect(l, x, y, z, s)));
        Particles.MOTHS.values().forEach(type -> add(type, (l, x, y, z, dx, dy, dz, s, r) -> new Insect(l, x, y, z, s)));
        for (int i = 0; i < 5; i++)
        {
            final int lifetime = i * 80 + 10;
            add(Particles.SMOKES.get(i), (l, x, y, z, dx, dy, dz, s, r) -> new Smoke(l, x, y, z, dx, dy, dz, s, r, lifetime));
        }
        ParticleProviderRegistry.getInstance().register(Particles.FALLING_LEAF, sprites -> (type, l, x, y, z, dx, dy, dz, r) ->
            new Falling(l, x, y, z, sprites, r, type.getState()));
        fluid(Particles.FLUID_DRIP, Hang::new);
        fluid(Particles.FLUID_FALL, Fall::new);
        fluid(Particles.FLUID_LAND, Land::new);
        fluid(Particles.BARREL_DRIP, BarrelDrip::new);
        fluid(Particles.BARREL_SPILL, BarrelSpill::new);
        ClientTickEvents.END_CLIENT_TICK.register(ParticlesClient::tickWind);
    }

    private static void add(SimpleParticleType type, Factory factory)
    {
        ParticleProviderRegistry.getInstance().register(type, sprites -> (option, l, x, y, z, dx, dy, dz, r) -> factory.create(l, x, y, z, dx, dy, dz, sprites, r));
    }

    private static void fluid(net.minecraft.core.particles.ParticleType<Particles.FluidOption> type, FluidFactory factory)
    {
        ParticleProviderRegistry.getInstance().register(type, sprites -> (option, l, x, y, z, dx, dy, dz, r) -> factory.create(l, x, y, z, option.fluid(), sprites, r));
    }

    private static void glint(SimpleParticleType type, int color)
    {
        ParticleProviderRegistry.getInstance().register(type, sprites -> {
            final var vanilla = new SuspendedTownParticle.HappyVillagerProvider(sprites);
            return (option, l, x, y, z, dx, dy, dz, r) -> {
                final Particle particle = vanilla.createParticle(option, l, x, y, z, dx, dy, dz, r);
                if (particle instanceof SingleQuadParticle quad) quad.setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f);
                return particle;
            };
        });
    }

    static Vec2 wind()
    {
        final var player = Minecraft.getInstance().player;
        return player == null ? Vec2.ZERO : WeatherClientClimate.wind(player);
    }

    /** Average groundwater where the player stands, in mm/year. */
    private static float groundwater(PlantSeasonClient.Frame frame)
    {
        final var player = Minecraft.getInstance().player;
        final LegacyClimate local = player == null ? null
            : WeatherClientClimate.localClimate(frame.level().getChunkSource().getChunkNow(player.getBlockX() >> 4, player.getBlockZ() >> 4));
        return Math.clamp(frame.rainfall() + (local == null ? 0 : local.baseGroundwater().getValue((player.getBlockX() & 15) / 16f, (player.getBlockZ() & 15) / 16f)), 0f, 500f);
    }

    /** Called for each block that the client animates, before its own effects. */
    public static void animate(BlockState state, Level level, BlockPos pos, RandomSource random)
    {
        if (!state.is(BlockTags.FLOWERS) || !MovementSlow.isPlant(state) || random.nextInt(200) != 0 || level.isRaining()) return;
        final PlantSeasonClient.Frame frame = PlantSeasonClient.frame();
        if (frame == null) return;
        final float rain = groundwater(frame);
        final SimpleParticleType particle = frame.dayTime() < 12_000 ? Particles.butterfly(frame.instantTemperature(), rain, random)
            : Particles.moth(frame.instantTemperature(), rain, random);
        if (particle != null) level.addParticle(particle, pos.getX() + random.nextFloat(), pos.getY() + random.nextFloat(), pos.getZ() + random.nextFloat(), 0, 0, 0);
    }

    static void animateLeaves(BlockState state, Level level, BlockPos pos, RandomSource random, boolean persistent)
    {
        if (!persistent && random.nextInt(30) == 0)
        {
            final PlantSeasonClient.Frame frame = PlantSeasonClient.frame();
            if (frame != null)
            {
                final int month = (frame.date().month().getValue() - 1 + (frame.north() ? 0 : 6)) % 12;
                if (month >= 8 && month <= 10 || wind().lengthSquared() > 0.42f * 0.42f) Particles.fallingLeaf(level, pos, state, random);
            }
        }
        Particles.dripRainwater(level, pos, random);
    }

    static boolean fancy()
    { return Minecraft.getInstance().options.cutoutLeaves().get(); }

    private static void tickWind(Minecraft client)
    {
        final ClientLevel level = client.level;
        final var player = client.player;
        final PlantSeasonClient.Frame frame = PlantSeasonClient.frame();
        if (!SurvivalHudConfig.windParticles || level == null || player == null || frame == null || client.isPaused() || level.getGameTime() % 2 != 0) return;
        final boolean boating = player.getVehicle() instanceof AbstractBoat;
        final Vec2 wind = wind();
        final float strength = wind.length();
        final int count = strength > 0.07f ? (int) (strength * 8) : boating ? 2 : 0;
        if (count == 0) return;
        final int hour = frame.date().hour();
        if ((hour == 0 || hour == 23) && !boating) return;
        final boolean raining = level.getRainLevel(0) > 0;
        if (frame.instantTemperature() > 0f && raining) return;
        final ParticleOptions particle = frame.instantTemperature() < 0f && raining ? Particles.SNOWFLAKE : Particles.WIND;
        final double xBias = wind.x > 0 ? 6 : -6, zBias = wind.y > 0 ? 6 : -6;
        final BlockPos pos = player.blockPosition();
        final RandomSource random = level.getRandom();
        for (int i = 0; i < count; i++)
        {
            final double x = pos.getX() + Mth.nextDouble(random, -12 - xBias, 12 - xBias), y = pos.getY() + Mth.nextDouble(random, -1, 6),
                z = pos.getZ() + Mth.nextDouble(random, -12 - zBias, 12 - zBias);
            if (level.canSeeSky(BlockPos.containing(x, y, z))) level.addParticle(particle, x, y, z, 0, 0, 0);
        }
    }

    private static int tint(ClientLevel level, BlockPos pos, BlockState state)
    {
        if (state.getBlock() instanceof BerryBranch.Leaves fruit) return switch (fruit.name)
        {
            case "cherry" -> 0xFB87FF; case "green_apple", "red_apple" -> 0xFCABFF; case "lemon" -> 0xD789D9; case "olive" -> 0xCEC6CF;
            case "orange" -> 0xFBF2FC; case "peach" -> 0xE67EBC; case "plum" -> 0xA546BD; default -> 0xFFFFFF;
        };
        BlockTintSource source = Minecraft.getInstance().getBlockColors().getTintSource(state, 0);
        if (source == null) source = BlockTintSources.foliage();
        return source.colorInWorld(state, level, pos);
    }

    private static int tint(ClientLevel level, BlockPos pos, Fluid fluid)
    {
        final BlockTintSource source = Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(fluid.defaultFluidState()).tintSource();
        return source == null ? 0xFFFFFF : source.colorInWorld(fluid.defaultFluidState().createLegacyBlock(), level, pos);
    }

    private abstract static class Base extends SingleQuadParticle
    {
        private final Layer layer;
        Base(ClientLevel level, double x, double y, double z, net.minecraft.client.renderer.texture.TextureAtlasSprite sprite, Layer layer)
        { super(level, x, y, z, sprite); this.layer = layer; }
        @Override protected Layer getLayer() { return layer; }
        void tint(int color) { setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f); }
        void previous() { xo = x; yo = y; zo = z; }
        FluidState fluidHere() { return level.getFluidState(BlockPos.containing(x, y, z)); }
    }

    private static final class Insect extends Base
    {
        private final SpriteSet sprites;
        Insect(ClientLevel level, double x, double y, double z, SpriteSet sprites)
        {
            super(level, x, y, z, sprites.first(), Layer.OPAQUE);
            xd = Mth.nextFloat(random, -0.1f, 0.1f); yd = Mth.nextFloat(random, -0.05f, 0.1f); zd = Mth.nextFloat(random, -0.1f, 0.1f);
            lifetime = 40 + random.nextInt(60);
            scale(0.5f + random.nextFloat());
            this.sprites = sprites;
            setSpriteFromAge(sprites);
        }
        @Override public void tick() { super.tick(); if (!removed) setSprite(sprites.get(age % 4, 4)); }
    }

    private static final class Bubble extends Base
    {
        Bubble(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites, RandomSource pick, boolean column)
        {
            super(level, x, y, z, sprites.get(pick), Layer.OPAQUE);
            setSize(0.02f, 0.02f);
            quadSize *= random.nextFloat() * 0.6f + 0.2f;
            xd = dx * 0.2 + (Math.random() * 2 - 1) * 0.02; yd = dy * 0.2 + (Math.random() * 2 - 1) * 0.02; zd = dz * 0.2 + (Math.random() * 2 - 1) * 0.02;
            lifetime = (int) ((column ? 40 : 8) / (Math.random() * 0.8 + 0.2));
        }
        @Override public void tick()
        {
            previous();
            if (age++ >= lifetime) remove();
            yd += 0.002;
            move(xd, yd, zd);
            xd *= 0.85f; yd *= 0.85f; zd *= 0.85f;
            if (fluidHere().isEmpty()) remove();
        }
    }

    private static final class BubbleDown extends Base
    {
        private float angle;
        BubbleDown(ClientLevel level, double x, double y, double z, SpriteSet sprites, RandomSource pick)
        {
            super(level, x, y, z, sprites.get(pick), Layer.OPAQUE);
            setSize(0.02f, 0.02f);
            quadSize *= random.nextFloat() * 0.6f + 0.2f;
            lifetime = (int) (Math.random() * 60) + 30;
            hasPhysics = false;
            yd = -0.05;
        }
        @Override public void tick()
        {
            previous();
            if (age++ >= lifetime) remove();
            xd = (xd + 0.6f * Mth.cos(angle)) * 0.07; zd = (zd + 0.6f * Mth.sin(angle)) * 0.07;
            move(xd, yd, zd);
            if (fluidHere().isEmpty() || onGround) remove();
            angle += 0.08f;
        }
    }

    private static final class WaterFlow extends Base
    {
        private final float offset;
        WaterFlow(ClientLevel level, double x, double y, double z, SpriteSet sprites, RandomSource pick)
        {
            super(level, x, y, z, sprites.get(pick), Layer.OPAQUE);
            setSize(0.02f, 0.02f);
            quadSize *= random.nextFloat() * 0.6f + 0.2f;
            follow(fluidHere(), 0);
            lifetime = 80 + random.nextInt(20);
            offset = random.nextFloat() - 0.5f;
        }
        private void follow(FluidState state, float turn)
        {
            if (state.hasProperty(RiverWater.FLOW))
            {
                final var flow = state.getValue(RiverWater.FLOW).getVector();
                xd = flow.x * 0.18 + xd * 0.02; zd = flow.z * 0.18 + zd * 0.02;
                oRoll = roll; roll += turn * 0.01f;
            }
            else { xd *= 0.98; zd *= 0.98; }
        }
        @Override public void tick()
        {
            previous();
            final BlockPos pos = BlockPos.containing(x, y, z);
            final FluidState state = level.getFluidState(pos);
            yo = y = pos.getY() + state.getHeight(level, pos) + offset * 0.05f;
            follow(state, offset);
            if (!state.hasProperty(RiverWater.FLOW) || !level.getBlockState(pos.above()).isAir()) lifetime = Math.min(lifetime, 10);
            if (lifetime-- <= 0) { remove(); level.addParticle(ParticleTypes.BUBBLE_POP, x, y, z, 0, 0, 0); }
            else move(xd, yd, zd);
        }
    }

    private static final class Steam extends Base
    {
        Steam(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites, RandomSource pick)
        {
            super(level, x, y, z, sprites.get(pick), Layer.TRANSLUCENT);
            setAlpha(0.2f);
            setLifetime((int) (12f / (random.nextFloat() * 0.9f + 0.1f)));
            final Vec2 wind = wind();
            final float strength = wind.length();
            xd = dx + (random.nextFloat() - 0.5f) * 0.02f + wind.x * strength * 0.05f;
            yd = dy + 0.1;
            zd = dz + (random.nextFloat() - 0.5f) * 0.02f + (wind.y * strength + 0.05f * 0.05f);
        }
    }

    private static final class Sleep extends Base
    {
        Sleep(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites, RandomSource pick)
        {
            super(level, x, y, z, sprites.get(pick), Layer.OPAQUE);
            quadSize *= 0.75f;
            lifetime = 60 + random.nextInt(12);
            xd = dx; yd = dy; zd = dz;
        }
    }

    private static final class Spark extends Base
    {
        Spark(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites, RandomSource pick)
        {
            super(level, x, y, z, sprites.get(pick), Layer.OPAQUE);
            rCol = random.nextFloat() * 0.3f + 0.6f; gCol = rCol - random.nextFloat() / 5f; bCol = 0;
            lifetime = 60 + random.nextInt(40);
            scale(Mth.nextFloat(random, 0.7f, 0.9f));
            xd = dx; yd = dy; zd = dz;
        }
        @Override public void tick()
        {
            previous();
            if (age++ >= lifetime) { remove(); return; }
            move(xd, yd, zd);
            if (speedUpWhenYMotionIsBlocked && y == yo) { xd *= 1.1; zd *= 1.1; }
            xd *= 0.9f; yd *= 0.7f; zd *= 0.9f; yd -= 0.03f;
            rCol = Mth.lerp(0.01f, rCol, 1); gCol *= 0.98f;
            if (onGround) xd = yd = zd = 0;
        }
    }

    private static final class Wind extends Base
    {
        private final float xBias, zBias, amplitude;
        Wind(ClientLevel level, double x, double y, double z, SpriteSet sprites, RandomSource pick)
        {
            super(level, x, y, z, sprites.get(pick), Layer.OPAQUE);
            final Vec2 wind = wind();
            lifetime = 100;
            age = random.nextInt(20);
            amplitude = random.nextFloat() * 0.034f;
            final float speed = 0.4f * (wind.length() * 0.2f + 0.9f) + amplitude;
            xBias = wind.x * speed * 2; zBias = wind.y * speed * 2;
            scale(random.nextFloat() * 0.4f + 0.1f);
        }
        @Override public void tick()
        {
            super.tick();
            // The argument order is the original one.
            yd = onGround ? 0.09f : Mth.lerp(yd, Mth.sin(age * 0.05f) * amplitude, 0.1f);
            xd = xBias; zd = zBias;
        }
    }

    private static final class Smoke extends Base
    {
        Smoke(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites, RandomSource pick, int life)
        {
            super(level, x, y, z, sprites.get(pick), Layer.TRANSLUCENT);
            scale(3f);
            setSize(0.25f, 0.25f);
            lifetime = random.nextInt(50) + life;
            gravity = 3.0E-6f;
            final Vec2 wind = wind();
            final float strength = wind.length();
            xd = dx + wind.x * strength * 0.05f; yd = dy + random.nextFloat() / 500f; zd = dz + wind.y * strength * 0.05f;
            setAlpha(0.92f);
        }
        @Override public void tick()
        {
            previous();
            if (age++ >= lifetime || alpha <= 0) { remove(); return; }
            xd += Particles.triangle(random) / 5000; zd += Particles.triangle(random) / 5000; yd -= gravity;
            move(xd, yd, zd);
            if (age >= lifetime - 60 && alpha > 0.01f) alpha -= 0.015f;
        }
    }

    private static final class Leaf extends Base
    {
        private final float windX, windZ;
        private final int xSign = random.nextBoolean() ? 1 : -1, zSign = random.nextBoolean() ? 1 : -1;
        private final double xMod = (random.nextFloat() - 0.5f) / 7, zMod = (random.nextFloat() - 0.5f) / 7;
        Leaf(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites, RandomSource pick, boolean tinted)
        {
            super(level, x, y, z, sprites.get(pick), Layer.TRANSLUCENT);
            lifetime = 60 + random.nextInt(20);
            xd = dx; yd = dy; zd = dz;
            scale(Mth.nextFloat(random, 1.8f, 2.6f));
            final BlockPos pos = BlockPos.containing(x, y, z);
            if (tinted) tint(ParticlesClient.tint(level, pos, level.getBlockState(pos)));
            final Vec2 wind = wind();
            final float strength = wind.length();
            windX = wind.x * strength * 0.4f; windZ = wind.y * strength * 0.4f;
        }
        @Override public void tick()
        {
            previous();
            if (age++ >= lifetime) remove();
            final float wave = Mth.sin(age / 12.5f), sway = 0.03f * wave;
            roll = 0.1f * wave * xSign;
            yd -= 0.001;
            move(xd, yd, zd);
            xd = sway * xSign + xMod + windX; yd *= 0.96; zd = sway * zSign + zMod + windZ;
            if (onGround && (alpha += 0.04f) >= 1) remove();
        }
    }

    private static final class Falling extends FallingLeavesParticle
    {
        private final float windX, windZ;
        Falling(ClientLevel level, double x, double y, double z, SpriteSet sprites, RandomSource pick, BlockState state)
        {
            super(level, x, y, z, sprites.get(pick), 0.25f, 2f, false, true, 1f, 0f);
            if (state != null)
            {
                final int color = ParticlesClient.tint(level, BlockPos.containing(x, y, z), state);
                setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f);
            }
            final Vec2 wind = wind();
            final float strength = wind.length();
            windX = wind.x * strength; windZ = wind.y * strength;
        }
        @Override public void move(double dx, double dy, double dz) { super.move(dx + windX, dy, dz + windZ); }
    }

    private static class Drip extends Base
    {
        private final Fluid type;
        Drip(ClientLevel level, double x, double y, double z, Fluid fluid, SpriteSet sprites, RandomSource pick)
        {
            super(level, x, y, z, sprites.get(pick), Layer.OPAQUE);
            setSize(0.01f, 0.01f);
            gravity = 0.06f;
            type = fluid;
            tint(ParticlesClient.tint(level, BlockPos.containing(x, y, z), fluid));
        }
        @Override public void tick()
        {
            previous();
            beforeMove();
            if (removed) return;
            yd -= gravity;
            move(xd, yd, zd);
            afterMove();
            if (removed) return;
            xd *= 0.98f; yd *= 0.98f; zd *= 0.98f;
            final BlockPos pos = BlockPos.containing(x, y, z);
            final FluidState state = level.getFluidState(pos);
            if (state.getType() == type && y < pos.getY() + state.getHeight(level, pos)) remove();
        }
        void beforeMove() { if (lifetime-- <= 0) remove(); }
        void afterMove() {}
    }

    private static final class Hang extends Drip
    {
        private final ParticleOptions falling;
        Hang(ClientLevel level, double x, double y, double z, Fluid fluid, SpriteSet sprites, RandomSource pick)
        { super(level, x, y, z, fluid, sprites, pick); falling = new Particles.FluidOption(Particles.FLUID_FALL, fluid); lifetime = 40; gravity *= 0.02f; }
        @Override void beforeMove() { if (lifetime-- <= 0) { remove(); level.addParticle(falling, x, y, z, xd, yd, zd); } }
        @Override void afterMove() { xd *= 0.02; yd *= 0.02; zd *= 0.02; }
    }

    private static class Fall extends Drip
    {
        private final ParticleOptions landing;
        Fall(ClientLevel level, double x, double y, double z, Fluid fluid, SpriteSet sprites, RandomSource pick)
        { super(level, x, y, z, fluid, sprites, pick); landing = new Particles.FluidOption(Particles.FLUID_LAND, fluid); lifetime = 40; gravity *= 0.02f; }
        @Override void afterMove() { if (onGround) { remove(); level.addParticle(landing, x, y, z, 0, 0, 0); } }
    }

    private static final class Land extends Drip
    {
        Land(ClientLevel level, double x, double y, double z, Fluid fluid, SpriteSet sprites, RandomSource pick)
        { super(level, x, y, z, fluid, sprites, pick); lifetime = (int) (16 / (Math.random() * 0.8 + 0.2)); }
    }

    private static final class BarrelDrip extends Fall
    {
        BarrelDrip(ClientLevel level, double x, double y, double z, Fluid fluid, SpriteSet sprites, RandomSource pick)
        {
            super(level, x, y, z, fluid, sprites, pick);
            final double dx = x - Mth.floor(x), dz = z - Mth.floor(z);
            if (dx < 0.5) xd = 0.01; else if (dx > 0.5) xd = -0.01; else if (dz < 0.5) zd = 0.01; else zd = -0.01;
        }
    }

    private static final class BarrelSpill extends Fall
    {
        BarrelSpill(ClientLevel level, double x, double y, double z, Fluid fluid, SpriteSet sprites, RandomSource pick)
        { super(level, x, y, z, fluid, sprites, pick); gravity = 0.06f; }
    }

    private ParticlesClient() {}
}

/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 * Model geometry adapted from TFC's AnemometerModel and CalendarClockModel.
 */
package net.dries007.tfc.fabric;

import java.util.Map;
import java.util.WeakHashMap;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

final class ClimateInstrumentsClient
{
    private static final ModelLayerLocation ANEMOMETER = new ModelLayerLocation(LFC.id("anemometer"), "main");
    private static final ModelLayerLocation CLOCK = new ModelLayerLocation(LFC.id("calendar_clock"), "main");
    private static final Identifier WIND_TEXTURE = LFC.id("textures/entity/anemometer.png");
    private static final Identifier CLOCK_TEXTURE = LFC.id("textures/entity/calendar_clock.png");
    private static final Identifier MONTH_TEXTURE = LFC.id("textures/entity/calendar_clock_month.png");

    static void register()
    {
        ModelLayerRegistry.registerModelLayer(ANEMOMETER, AnemometerModel::createBodyLayer);
        ModelLayerRegistry.registerModelLayer(CLOCK, ClockModel::createBodyLayer);
        final BlockEntityRendererProvider<ClimateInstruments.Data, State> anemometer = context -> new Renderer(context, false);
        final BlockEntityRendererProvider<ClimateInstruments.Data, State> clock = context -> new Renderer(context, true);
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("anemometer"), anemometer);
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("calendar_clock"), clock);
    }

    static final class State extends BlockEntityRenderState
    {
        float wind, minute, hour, month;
        Direction facing = Direction.UP;
        boolean monthFace;
    }

    private static final class Rotation
    {
        long tick = Long.MIN_VALUE;
        float angle, speed;
    }

    private static final class Renderer implements BlockEntityRenderer<ClimateInstruments.Data, State>
    {
        private final boolean clock;
        private final AnemometerModel windModel;
        private final ClockModel clockModel;
        private final Map<ClimateInstruments.Data, Rotation> rotations = new WeakHashMap<>();
        Renderer(BlockEntityRendererProvider.Context context, boolean clock)
        {
            this.clock = clock;
            windModel = clock ? null : new AnemometerModel(context.bakeLayer(ANEMOMETER));
            clockModel = clock ? new ClockModel(context.bakeLayer(CLOCK)) : null;
        }
        @Override public State createRenderState() { return new State(); }
        @Override public void extractRenderState(ClimateInstruments.Data data, State state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
        {
            BlockEntityRenderer.super.extractRenderState(data, state, partial, camera, overlay);
            if (data.getLevel() == null) return;
            if (clock)
            {
                state.facing = data.getBlockState().getValue(ClimateInstruments.FACING);
                state.monthFace = data.getBlockState().getValue(ClimateInstruments.CLOCK_MODE) == ClimateInstruments.ClockMode.MONTH;
                final var player = Minecraft.getInstance().player;
                if (player != null) CalendarSystem.clientDate(player).ifPresent(date -> {
                    state.minute = (float) (2 * Math.PI * Math.floorMod(date.ticks(), CalendarDate.HOUR) / CalendarDate.HOUR);
                    state.hour = (float) (4 * Math.PI * date.fractionOfDay());
                    state.month = (float) (2 * Math.PI * date.fractionOfYear());
                });
            }
            else
            {
                final Rotation rotation = rotations.computeIfAbsent(data, ignored -> new Rotation());
                final long now = data.getLevel().getGameTime();
                if (rotation.tick == Long.MIN_VALUE || now < rotation.tick) rotation.tick = now;
                final long elapsed = Math.min(100, now - rotation.tick);
                final float target = Math.clamp(data.getBlockState().getValue(ClimateInstruments.POWER) / 8f, 0f, 1f);
                for (long i = 0; i < elapsed; i++)
                {
                    rotation.angle = (float) Math.IEEEremainder(rotation.angle + rotation.speed, 2 * Math.PI);
                    final float step = (float) (2 * Math.PI * 0.0005);
                    rotation.speed += Math.clamp(target - rotation.speed, -step, step);
                }
                rotation.tick = now;
                state.wind = rotation.angle + rotation.speed * partial;
            }
        }
        @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
        {
            pose.pushPose();
            pose.translate(.5, 1.5, .5);
            pose.scale(-1, -1, 1);
            if (clock)
            {
                switch (state.facing)
                {
                    case NORTH -> { pose.translate(0, 1, -1); pose.rotateDegrees(Axis.XP, 90); }
                    case SOUTH -> { pose.translate(0, 1, 1); pose.rotateDegrees(Axis.XN, 90); pose.rotateDegrees(Axis.YN, 180); }
                    case EAST -> { pose.translate(-1, 1, 0); pose.rotateDegrees(Axis.ZN, 90); pose.rotateDegrees(Axis.YP, 90); }
                    case WEST -> { pose.translate(1, 1, 0); pose.rotateDegrees(Axis.ZP, 90); pose.rotateDegrees(Axis.YN, 90); }
                    case DOWN -> { pose.translate(0, 2, 0); pose.rotateDegrees(Axis.ZP, 180); }
                    default -> { }
                }
                final Identifier texture = state.monthFace ? MONTH_TEXTURE : CLOCK_TEXTURE;
                collector.submitModel(clockModel, state, pose, RenderTypes.entityCutout(texture), state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            }
            else collector.submitModel(windModel, state, pose, RenderTypes.entityCutout(WIND_TEXTURE), state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
    }

    private static final class AnemometerModel extends Model<State>
    {
        private final ModelPart spinny;
        AnemometerModel(ModelPart root) { super(root, RenderTypes::entityCutout); spinny = root.getChild("spinny"); }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        PartDefinition post = partdefinition.addOrReplaceChild("post", CubeListBuilder.create().texOffs(16, 15).addBox(-1.0F, -7.0F, -1.0F, 1.0F, 5.0F, 2.0F, new CubeDeformation(0.0F))
            .texOffs(0, 21).addBox(-1.0F, -7.0F, -1.0F, 2.0F, 5.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 24.0F, 0.0F));

        PartDefinition base = partdefinition.addOrReplaceChild("base", CubeListBuilder.create().texOffs(0, 12).addBox(-2.0F, -2.0F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 24.0F, 0.0F));

        PartDefinition spinny = partdefinition.addOrReplaceChild("spinny", CubeListBuilder.create().texOffs(0, 0).addBox(-5.5F, -11.001F, -5.5F, 11.0F, 1.0F, 11.0F, new CubeDeformation(0.0F))
            .texOffs(6, 18).addBox(-7.75F, -11.0F, -1.0F, 2.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 28.0F, 0.0F));

        PartDefinition cube_r1 = spinny.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(6, 18).addBox(-1.0F, -2.0F, -1.0F, 2.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, -9.0F, 6.5F, 0.0F, 1.5708F, 0.0F));

        PartDefinition cube_r2 = spinny.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(6, 18).addBox(-1.0F, -2.0F, -1.0F, 2.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, -9.0F, -6.5F, 0.0F, -1.5708F, 0.0F));

        PartDefinition cube_r3 = spinny.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(6, 18).addBox(-1.0F, -2.0F, -1.0F, 2.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(6.5F, -9.0F, 0.0F, 0.0F, 3.1416F, 0.0F));

        return LayerDefinition.create(meshdefinition, 64, 64);
    }
        @Override public void setupAnim(State state) { super.setupAnim(state); spinny.yRot = state.wind; }
    }
    private static final class ClockModel extends Model<State>
    {
        private final ModelPart month, hour, minute;
        ClockModel(ModelPart root)
        {
            super(root, RenderTypes::entityCutout);
            month = root.getChild("month_hand"); hour = root.getChild("hour_hand"); minute = root.getChild("minute_hand");
        }
    public static LayerDefinition createBodyLayer()
    {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        PartDefinition static_parts = partdefinition.addOrReplaceChild("static_parts", CubeListBuilder.create().texOffs(0, 15).addBox(-15.0F, -1.0F, 1.0F, 14.0F, 1.0F, 14.0F, new CubeDeformation(0.0F))
            .texOffs(0, 0).addBox(-15.0F, -2.0F, 1.0F, 14.0F, 1.0F, 14.0F, new CubeDeformation(0.0F)), PartPose.offset(8.0F, 24.0F, -8.0F));

        PartDefinition month_hand = partdefinition.addOrReplaceChild("month_hand", CubeListBuilder.create().texOffs(15, 30).addBox(-0.5F, -2.49F, -6.5F, 1.0F, 1.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 25.25F, 0.0F));

        PartDefinition hour_hand = partdefinition.addOrReplaceChild("hour_hand", CubeListBuilder.create().texOffs(29, 30).addBox(-0.5F, -1.51F, -4.5F, 1.0F, 1.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 24.25F, 0.0F));

        PartDefinition minute_hand = partdefinition.addOrReplaceChild("minute_hand", CubeListBuilder.create().texOffs(0, 30).addBox(-0.5F, -2.52F, -6.5F, 1.0F, 1.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 25.25F, 0.0F));

        return LayerDefinition.create(meshdefinition, 64, 64);
    }
        @Override public void setupAnim(State state)
        {
            super.setupAnim(state);
            month.yRot = state.month + (float) Math.PI;
            hour.yRot = state.hour + (float) Math.PI;
            minute.yRot = state.minute + (float) Math.PI;
        }
    }
}

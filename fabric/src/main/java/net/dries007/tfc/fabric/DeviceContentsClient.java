/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/** What lies inside an open barrel, a crucible, a charcoal forge and a lobster trap. */
abstract class DeviceContentsClient<T extends BlockEntity> implements BlockEntityRenderer<T, DeviceContentsClient.State>
{
    static void register()
    {
        final BlockEntityRendererProvider<BarrelData, State> barrel = Barrels::new;
        final BlockEntityRendererProvider<CrucibleData, State> crucible = Crucibles::new;
        final BlockEntityRendererProvider<ForgeData, State> forge = Forges::new;
        final BlockEntityRendererProvider<LobsterTrapData, State> trap = Traps::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("barrel"), barrel);
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("crucible"), crucible);
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("charcoal_forge"), forge);
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("lobster_trap"), trap);
    }

    static final class State extends BlockEntityRenderState
    {
        final ItemStackRenderState[] items = new ItemStackRenderState[9];
        final int[] glow = new int[9];
        boolean surface;
        float from, to, height, turn;
        int color;
        TextureAtlasSprite sprite;

        State() { for (int i = 0; i < items.length; i++) items[i] = new ItemStackRenderState(); }
    }

    private final ItemModelResolver models;

    private DeviceContentsClient(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(T data, State state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(data, state, partial, camera, overlay);
        for (ItemStackRenderState item : state.items) item.clear();
        state.surface = false;
        extract(data, state);
    }

    abstract void extract(T data, State state);

    void item(T data, State state, int index, ItemStack stack)
    {
        if (!stack.isEmpty()) models.updateForTopItem(state.items[index], stack, ItemDisplayContext.FIXED, data.getLevel(), null, index);
    }

    private static void surface(State state, Identifier texture, int color, float inset, float height)
    {
        state.surface = true;
        state.sprite = Minecraft.getInstance().getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_BLOCKS, texture));
        state.color = color;
        state.from = inset;
        state.to = 1f - inset;
        state.height = height;
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
    {
        for (int i = 0; i < state.items.length; i++)
        {
            if (state.items[i].isEmpty()) continue;
            pose.pushPose();
            place(pose, state, i);
            state.items[i].submit(pose, collector, HeatGlow.light(state.lightCoords, state.glow[i]), OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
        if (!state.surface) return;
        final float a = state.from, b = state.to, y = state.height;
        final int color = state.color, light = state.lightCoords;
        final TextureAtlasSprite sprite = state.sprite;
        collector.submitCustomGeometry(pose, RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS), (matrix, out) -> {
            final float[][] corners = {{a, a}, {a, b}, {b, b}, {b, a}};
            for (float[] corner : corners)
                out.addVertex(matrix, corner[0], y, corner[1]).setColor(color).setUv(sprite.getU(corner[0]), sprite.getV(corner[1]))
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0, 1, 0);
        });
    }

    void place(PoseStack pose, State state, int index) {}

    private static final class Barrels extends DeviceContentsClient<BarrelData>
    {
        private static final Identifier LIQUID = Identifier.withDefaultNamespace("block/water_still");

        Barrels(BlockEntityRendererProvider.Context context) { super(context); }

        @Override
        void extract(BarrelData barrel, State state)
        {
            if (barrel.sealed() || barrel.getBlockState().getValue(Barrel.FACING) != Direction.UP) return;
            if (!barrel.tank.variant.isBlank() && barrel.tank.amount > 0)
            {
                final float fill = Math.min(1f, (float) barrel.tank.amount / Math.max(1L, TFCConfig.CLIENT_SERVER.barrelCapacity.get() * BarrelData.PER_MB));
                final float narrow = fill > 0.03f ? 0f : (0.03f - fill) * 7f;
                surface(state, LIQUID, FirepitPotRenderer.fluidColor(barrel.tank.variant, barrel), 0.1875f + narrow, 0.140625f + 0.734375f * fill);
            }
            item(barrel, state, 0, barrel.inventory.getItem(2));
        }

        @Override
        void place(PoseStack pose, State state, int index)
        {
            pose.translate(0.5f, 0.15625f, 0.5f);
            pose.scale(0.5f, 0.5f, 0.5f);
            pose.rotateDegrees(Axis.XP, 90f);
        }
    }

    private static final class Crucibles extends DeviceContentsClient<CrucibleData>
    {
        Crucibles(BlockEntityRendererProvider.Context context) { super(context); }

        @Override
        void extract(CrucibleData crucible, State state)
        {
            if (crucible.alloy.amount() > 0)
                surface(state, LFC.id("block/molten_still"), PotteryMetalClient.color(crucible.shownMetal()), 3f / 16f,
                    (13f * Math.min(1f, (float) crucible.alloy.amount() / Math.max(1, TFCConfig.CLIENT_SERVER.crucibleCapacity.get())) + 2f) / 16f);
        }
    }

    private static final class Forges extends DeviceContentsClient<ForgeData>
    {
        private static final float[][] POSITIONS = {
            {0.25f, 0.25f}, {0.25f, 0.75f}, {0.75f, 0.25f}, {0.75f, 0.75f}, {0.5f, 0.5f},
            {0.8f, 0.9f}, {0.6f, 0.9f}, {0.4f, 0.9f}, {0.2f, 0.9f}
        };

        Forges(BlockEntityRendererProvider.Context context) { super(context); }

        @Override
        void extract(ForgeData forge, State state)
        {
            state.turn = 360f * (System.currentTimeMillis() & 0x3fffL) / 0x3fffL;
            for (int i = 0; i < POSITIONS.length; i++)
            {
                item(forge, state, i, forge.getItem(ForgeData.INPUT + i));
                state.glow[i] = forge.glow(i);
            }
        }

        @Override
        void place(PoseStack pose, State state, int index)
        {
            pose.translate(POSITIONS[index][0], 15f / 16f, POSITIONS[index][1]);
            pose.scale(0.33f, 0.33f, 0.33f);
            pose.rotateDegrees(Axis.YP, state.turn);
        }
    }

    private static final class Traps extends DeviceContentsClient<LobsterTrapData>
    {
        Traps(BlockEntityRendererProvider.Context context) { super(context); }

        @Override
        void extract(LobsterTrapData trap, State state)
        {
            state.turn = 180f - trap.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING).toYRot();
            for (int i = 0; i < trap.items.size(); i++) item(trap, state, i, trap.items.get(i));
        }

        @Override
        void place(PoseStack pose, State state, int index)
        {
            pose.translate(0.5f, 0f, 0.5f);
            pose.rotateDegrees(Axis.YP, state.turn);
            pose.translate(-0.5f, 0f, -0.5f);
            pose.translate((4 + 4 * (index % 3)) / 16f, 1.1f / 16f, (8 + 4 * (index / 3)) / 16f);
            pose.rotateDegrees(Axis.XP, 90f);
            pose.rotateDegrees(Axis.ZP, index * 47f);
            pose.scale(0.35f, 0.35f, 0.35f);
        }
    }
}

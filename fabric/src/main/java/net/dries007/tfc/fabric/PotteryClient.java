/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.function.IntFunction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class PotteryClient implements BlockEntityRenderer<PotteryKiln.KilnData, PotteryClient.State>
{
    private final ItemModelResolver models;

    static void register()
    {
        PotteryMetalClient.register();
        final BlockEntityRendererProvider<PotteryKiln.KilnData, State> provider = PotteryClient::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("pit_kiln"), provider);
        final BlockEntityRendererProvider<PotteryPlacedItem.Data, State> placed = PotteryPlacedClient::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("placed_item"), placed);
        PotteryLargeVesselClient.register();
        PotteryQuernClient.register();
    }

    private PotteryClient(BlockEntityRendererProvider.Context context)
    {
        models = context.itemModelResolver();
    }

    static final class State extends BlockEntityRenderState
    {
        final ItemStackRenderState[] items = new ItemStackRenderState[4];
        boolean large;
        final float[] rotations = new float[4];

        State()
        {
            for (int i = 0; i < 4; i++) items[i] = new ItemStackRenderState();
        }
    }

    @Override
    public State createRenderState()
    {
        return new State();
    }

    @Override
    public void extractRenderState(PotteryKiln.KilnData kiln, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(kiln, state, partialTick, camera, overlay);
        System.arraycopy(kiln.rotations, 0, state.rotations, 0, state.rotations.length);
        extractItems(models, kiln, state, kiln::displayed, kiln.holdingLarge());
    }

    static void extractItems(ItemModelResolver models, BlockEntity entity, State state, IntFunction<ItemStack> items, boolean large)
    {
        state.large = large;
        for (int i = 0; i < 4; i++)
        {
            final ItemStack stack = items.apply(i);
            state.items[i].clear();
            if (stack.isEmpty()) continue;
            final var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            final String name = id.getPath();
            ItemStack display = stack;
            if (id.getNamespace().equals(LFC.MOD_ID) && (name.startsWith("ceramic/") && !name.contains("large_vessel") && !name.endsWith("flower_pot") && (name.endsWith("jug") || name.endsWith("pot") || name.endsWith("vessel"))
                || name.startsWith("jar/") || name.equals("empty_jar") || name.equals("empty_jar_with_lid")))
            {
                display = stack.copy();
                display.set(DataComponents.ITEM_MODEL, LFC.id("placed/" + name));
            }
            models.updateForTopItem(state.items[i], display, ItemDisplayContext.FIXED, entity.getLevel(), null, i);
        }
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
    {
        submitItems(state, pose, collector);
    }

    static void submitItems(State state, PoseStack pose, SubmitNodeCollector collector)
    {
        for (int i = 0; i < 4; i++)
        {
            final ItemStackRenderState item = state.items[i];
            if (item.isEmpty()) continue;
            final float x = state.large ? 0.5f : 0.75f - (i % 2) * 0.5f;
            final float z = state.large ? 0.5f : 0.75f - (i / 2) * 0.5f;
            final AABB box = item.getModelBoundingBox();
            final boolean flat = !item.usesBlockLight();
            final double width = Math.max(box.getXsize(), flat ? box.getYsize() : box.getZsize());
            final float scale = (float) Math.min(1, (state.large ? 0.95 : 0.45) / Math.max(width, 0.01));
            pose.pushPose();
            pose.translate(x, 0.002f, z);
            pose.scale(scale, scale, scale);
            pose.rotateDegrees(Axis.YP, state.rotations[i]);
            if (flat) pose.rotateDegrees(Axis.XP, 90);
            pose.translate(-box.getCenter().x(), flat ? -box.getCenter().y() : -box.minY, flat ? -box.maxZ : -box.getCenter().z());
            item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
    }
}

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
import net.minecraft.world.phys.Vec3;

final class PotteryClient implements BlockEntityRenderer<PotteryKiln.KilnData, PotteryClient.State>
{
    private final ItemModelResolver models;

    static void register()
    {
        Pottery.vrActive = VivecraftIntegration.detect();
        PotteryMetalClient.register();
        final BlockEntityRendererProvider<PotteryKiln.KilnData, State> provider = PotteryClient::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("pit_kiln"), provider);
        final BlockEntityRendererProvider<PotteryPlacedItem.Data, State> placed = PotteryPlacedClient::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("placed_item"), placed);
        PotteryLargeVesselClient.register();
        PotteryQuernClient.register();
    }

    @Override public int getViewDistance() { return 24; }

    private PotteryClient(BlockEntityRendererProvider.Context context)
    {
        models = context.itemModelResolver();
    }

    static final class State extends BlockEntityRenderState
    {
        final ItemStackRenderState[] items = new ItemStackRenderState[4];
        boolean large;
        final float[] rotations = new float[4];
        final boolean[] custom = new boolean[4], flat = new boolean[4], shield = new boolean[4], anvil = new boolean[4];
        float positionOffset;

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
        final var pos = entity.getBlockPos();
        state.positionOffset = (pos.getX() % 2 == 0 ? -0.001f : 0f) + (pos.getZ() % 2 == 0 ? -0.002f : 0f);
        for (int i = 0; i < 4; i++)
        {
            final ItemStack stack = items.apply(i);
            state.items[i].clear();
            state.custom[i] = state.flat[i] = state.shield[i] = state.anvil[i] = false;
            if (stack.isEmpty()) continue;
            final var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            final String name = id.getPath();
            ItemStack display = stack;
            if (id.getNamespace().equals(LFC.MOD_ID) && (name.startsWith("ceramic/") && !name.contains("large_vessel") && !name.endsWith("flower_pot") && (name.endsWith("jug") || name.endsWith("pot") || name.endsWith("vessel"))
                || name.startsWith("jar/") || name.equals("empty_jar") || name.equals("empty_jar_with_lid") || name.equals("wrought_iron_grill")))
            {
                display = stack.copy();
                display.set(DataComponents.ITEM_MODEL, LFC.id("placed/" + name));
                state.custom[i] = true;
            }
            state.flat[i] = stack.getItem() instanceof net.minecraft.world.item.ShieldItem
                || stack.getItem() instanceof net.minecraft.world.item.TridentItem || stack.getItem() instanceof KnappingTools.Javelin;
            state.shield[i] = id.getNamespace().equals(LFC.MOD_ID) && name.startsWith("metal/shield/");
            state.anvil[i] = id.getNamespace().equals(LFC.MOD_ID) && name.startsWith("metal/anvil/");
            models.updateForTopItem(state.items[i], display, ItemDisplayContext.NONE, entity.getLevel(), null, i);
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
            final int slotX = i % 2 == 0 ? 1 : 0, slotZ = i < 2 ? 1 : 0;
            pose.pushPose();
            if (state.custom[i])
            {
                // Item models are centered by NONE; compensate to draw the source block model at its corner.
                pose.translate((state.large ? 0 : slotX * .5) + .5, .5 - .0001, (state.large ? 0 : slotZ * .5) + .5);
            }
            else
            {
                final boolean flat = state.flat[i] || !item.usesBlockLight();
                if (state.large)
                {
                    pose.translate(.5, (flat ? .03125 : .25) + state.positionOffset, .5);
                }
                else
                {
                    pose.translate(.25 + slotX * .5, flat ? .03125 : .125, .25 + slotZ * .5);
                    pose.scale(.5f, .5f, .5f);
                    pose.translate(0, i * -.0001f, 0);
                }
                if (flat) { pose.rotateDegrees(Axis.XP, 90); pose.rotateDegrees(Axis.ZP, state.rotations[i]); }
                else pose.rotateDegrees(Axis.YP, state.rotations[i]);
                if (state.shield[i]) pose.scale(.5f, .5f, .5f);
                if (state.anvil[i]) pose.translate(0, .125, 0);
            }
            item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
    }
}

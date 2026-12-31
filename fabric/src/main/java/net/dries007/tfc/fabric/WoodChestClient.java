/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.model.object.chest.ChestModel;
import net.minecraft.client.renderer.MultiblockChestResources;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.blockentity.state.ChestRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.sprite.SpriteGetter;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.Registry;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.phys.Vec3;

final class WoodChestClient extends ChestRenderer<WoodChest.Data>
{
    private final MultiblockChestResources<ChestModel> models;
    private final SpriteGetter sprites;

    static void register()
    {
        final MenuScreens.ScreenConstructor<ChestMenu, ContainerScreen> singleScreen = ContainerScreen::new;
        final MenuScreens.ScreenConstructor<ChestMenu, ContainerScreen> doubleScreen = ContainerScreen::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("chest_9x2"), singleScreen);
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("chest_9x4"), doubleScreen);
        final BlockEntityRendererProvider<WoodChest.Data, ChestRenderState> normal = WoodChestClient::new;
        final BlockEntityRendererProvider<WoodChest.Data, ChestRenderState> trapped = WoodChestClient::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("chest"), normal);
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("trapped_chest"), trapped);
    }

    private WoodChestClient(BlockEntityRendererProvider.Context context)
    {
        super(context);
        sprites = context.sprites();
        models = ChestRenderer.LAYERS.map(layer -> new ChestModel(context.bakeLayer(layer)));
    }

    private static final class State extends ChestRenderState
    {
        String wood = "oak";
        boolean trapped;
    }

    @Override public ChestRenderState createRenderState() { return new State(); }

    @Override
    public void extractRenderState(WoodChest.Data chest, ChestRenderState state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        super.extractRenderState(chest, state, partialTick, camera, overlay);
        if (chest.getBlockState().getBlock() instanceof WoodChest block)
        {
            final State s = (State) state;
            s.wood = block.wood;
            s.trapped = block.trapped;
        }
    }

    @Override
    public void submit(ChestRenderState original, PoseStack pose, SubmitNodeCollector output, CameraRenderState camera)
    {
        final State state = (State) original;
        final String prefix = state.trapped ? "trapped" : "normal";
        final String folder = state.type == ChestType.LEFT ? prefix + "_left" : state.type == ChestType.RIGHT ? prefix + "_right" : prefix;
        final SpriteId texture = Sheets.CHEST_MAPPER.apply(LFC.id(folder + "/" + state.wood));
        final ChestModel model = models.select(state.type);
        final float closed = 1f - state.open;
        final float openness = 1f - closed * closed * closed;
        pose.pushPose();
        pose.mulPose(ChestRenderer.modelTransformation(state.facing));
        output.submitModel(model, openness, pose, state.lightCoords, OverlayTexture.NO_OVERLAY, -1, texture, sprites, 0);
        if (state.breakProgress != null)
            output.order(1).submitCrumblingOverlay(model, openness, pose, texture.renderType(model.renderType()),
                state.lightCoords, OverlayTexture.NO_OVERLAY, -1, state.breakProgress);
        pose.popPose();
    }
}

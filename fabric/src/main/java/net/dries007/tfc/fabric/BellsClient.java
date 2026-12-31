/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.bell.BellModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.sprite.SpriteGetter;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.world.phys.Vec3;

final class BellsClient implements BlockEntityRenderer<Bells.Data,BellsClient.State>
{
    private static final SpriteId BRASS=new SpriteId(TextureAtlas.LOCATION_BLOCKS,LFC.id("entity/bell/brass"));
    private static final SpriteId BRONZE=new SpriteId(TextureAtlas.LOCATION_BLOCKS,LFC.id("entity/bell/bronze"));
    private final SpriteGetter sprites; private final BellModel model;
    static void register()
    {
        BlockEntityRendererProvider<Bells.Data,State> renderer=BellsClient::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,LFC.id("bell"),renderer);
    }
    private BellsClient(BlockEntityRendererProvider.Context context) { sprites=context.sprites(); model=new BellModel(context.bakeLayer(ModelLayers.BELL)); }
    static final class State extends BlockEntityRenderState { float ticks; Direction direction; boolean bronze; }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(Bells.Data bell,State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(bell,state,partial,camera,overlay);
        state.ticks=bell.ticks+partial; state.direction=bell.shaking?bell.clickDirection:null;
        state.bronze=bell.getBlockState().is(LFC.block("bronze_bell"));
    }
    @Override public void submit(State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera)
    {
        BellModel.State animation=new BellModel.State(state.ticks,state.direction); model.setupAnim(animation);
        SpriteId sprite=state.bronze?BRONZE:BRASS;
        collector.submitModel(model,animation,pose,state.lightCoords,OverlayTexture.NO_OVERLAY,-1,sprite,sprites,0);
        if(state.breakProgress!=null)
            collector.order(1).submitCrumblingOverlay(model,animation,pose,sprite.renderType(model.renderType()),state.lightCoords,OverlayTexture.NO_OVERLAY,-1,state.breakProgress);
    }
}

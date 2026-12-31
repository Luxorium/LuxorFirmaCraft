/* Licensed under the EUPL, Version 1.2. Geometry adapted from TFC VaneModel. */
package net.dries007.tfc.fabric;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
final class VaneClient implements BlockEntityRenderer<Vane.Data,VaneClient.State> {
 private static final Identifier TEXTURE=LFC.id("textures/entity/vane.png");
 private static final ModelLayerLocation LAYER=new ModelLayerLocation(LFC.id("vane"),"main");
 static void register() { ModelLayerRegistry.registerModelLayer(LAYER,WindModel::layer); BlockEntityRendererProvider<Vane.Data,State> provider=VaneClient::new; Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,LFC.id("vane"),provider); }
 static final class State extends BlockEntityRenderState { float angle; boolean attached; }
 private record Pose(float angle,boolean attached) {}
 private static final class WindModel extends Model<Pose> {
  private final ModelPart base,spinny;
  WindModel(ModelPart root) { super(root,RenderTypes::entityCutout); base=root.getChild("base"); spinny=root.getChild("spinny"); }
  @Override public void setupAnim(Pose state) { super.setupAnim(state); base.visible=!state.attached(); spinny.yRot=state.angle()+(float)Math.PI/2; }
  static LayerDefinition layer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        PartDefinition base = partdefinition.addOrReplaceChild("base", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));

        PartDefinition cube_r1 = base.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(48, 58).addBox(-2.0F, -2.0F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 1.5708F, 0.0F));

        PartDefinition static_parts = partdefinition.addOrReplaceChild("static", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));

        PartDefinition cube_r2 = static_parts.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(0, 1).addBox(0.0F, -7.0F, -8.0F, 1.0F, 7.0F, 16.0F, new CubeDeformation(0.0F))
            .texOffs(0, 33).addBox(-8.0F, -7.0F, 0.0F, 16.0F, 7.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 1.5708F, 0.0F));

        PartDefinition spinny = partdefinition.addOrReplaceChild("spinny", CubeListBuilder.create(), PartPose.offset(0.0F, 21.0F, 0.0F));

        PartDefinition cube_r3 = spinny.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(0, 48).addBox(-8.0F, -18.0F, 0.0F, 16.0F, 15.0F, 1.0F, new CubeDeformation(0.0F))
            .texOffs(1, 0).addBox(0.0F, -18.0F, -1.0F, 1.0F, 15.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 1.5708F, 0.0F));

        return LayerDefinition.create(meshdefinition, 64, 64);
  }
 }
 private final WindModel model;
 VaneClient(BlockEntityRendererProvider.Context context) { model=new WindModel(context.bakeLayer(LAYER)); }
 @Override public State createRenderState() { return new State(); }
 @Override public void extractRenderState(Vane.Data data,State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay) {
  BlockEntityRenderer.super.extractRenderState(data,state,partial,camera,overlay); state.angle=data.angle(partial); state.attached=data.getBlockState().getValue(Vane.ATTACHED);
 }
 @Override public void submit(State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera) {
  pose.pushPose(); pose.translate(.5,1.5,.5); pose.scale(-1,-1,1); if(state.attached) pose.translate(0,.5625,0);
  collector.submitModel(model,new Pose(state.angle,state.attached),pose,RenderTypes.entityCutout(TEXTURE),state.lightCoords,OverlayTexture.NO_OVERLAY,0); pose.popPose();
 }
}

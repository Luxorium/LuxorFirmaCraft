/* Licensed under the EUPL, Version 1.2. Original TFC blade geometry. */
package net.dries007.tfc.fabric;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.rendertype.RenderTypes;
final class MechanicalBladeModels {
 record Pose(float angle, boolean colored, boolean extras) {}
 static final class Blade extends Model<Pose> {
  final ModelPart main, blade, extras;
  Blade(ModelPart root) { super(root, RenderTypes::entityCutout); main=root.getChild("main"); blade=root.getChild("blade"); extras=root.hasChild("extras") ? root.getChild("extras") : null; }
  @Override public void setupAnim(Pose state) { super.setupAnim(state); main.xRot=blade.xRot=-state.angle(); main.visible=!state.colored() && !state.extras(); blade.visible=state.colored(); if(extras!=null) { extras.xRot=-state.angle(); extras.visible=state.extras(); } }
 }
 static LayerDefinition cloth() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        PartDefinition blade = partdefinition.addOrReplaceChild("blade", CubeListBuilder.create().texOffs(0, 99).addBox(-1.0F, 1.5F, -94.5F, 2.0F, 13.0F, 80.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 24.0F, 0.0F));

        PartDefinition main = partdefinition.addOrReplaceChild("main", CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, -1.5F, -94.5F, 4.0F, 3.0F, 96.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 24.0F, 0.0F));

        return LayerDefinition.create(meshdefinition, 256, 256);
 }
 static LayerDefinition lattice() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        PartDefinition main = partdefinition.addOrReplaceChild("main", CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, -1.5F, -94.5F, 4.0F, 3.0F, 96.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 24.0F, 0.0F));

        PartDefinition blade = partdefinition.addOrReplaceChild("blade", CubeListBuilder.create().texOffs(98, 29).addBox(-1.0F, 1.5F, -12.5F, 2.0F, 13.0F, 1.0F, new CubeDeformation(0.0F))
            .texOffs(17, 16).addBox(-1.0F, 13.5F, -93.5F, 2.0F, 1.0F, 81.0F, new CubeDeformation(0.0F))
            .texOffs(98, 29).addBox(-1.0F, 1.5F, -94.5F, 2.0F, 13.0F, 1.0F, new CubeDeformation(0.0F))
            .texOffs(0, 163).addBox(-1.0F, 1.5F, -93.5F, 1.0F, 12.0F, 81.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 24.0F, 0.0F));

        return LayerDefinition.create(meshdefinition, 256, 256);
 }
 static LayerDefinition rustic() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        PartDefinition main = partdefinition.addOrReplaceChild("main", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));

        PartDefinition cube_r1 = main.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(-2, -2).addBox(-0.5F, -1.0F, -97.0F, 1.0F, 2.0F, 98.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.3142F, 0.0F, 0.0F));

        PartDefinition cube_r2 = main.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(-2, -2).addBox(-0.499F, -1.0F, -97.0F, 1.0F, 2.0F, 98.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, -0.3142F, 0.0F, 0.0F));

        PartDefinition blade = partdefinition.addOrReplaceChild("blade", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));

        PartDefinition blade1 = blade.addOrReplaceChild("blade1", CubeListBuilder.create(), PartPose.offsetAndRotation(0.0F, 0.0F, 1.0F, -0.3142F, 0.0F, 0.0F));

        PartDefinition cube_r3 = blade1.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(112, 170).addBox(-1.0F, -9.0F, -97.0F, 1.0F, 15.0F, 71.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.096F, 0.0F, 0.3491F));

        PartDefinition cube_r4 = blade1.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(1, 155).addBox(-1.0F, -5.0F, -97.0F, 1.0F, 15.0F, 71.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, -0.096F, 0.0F, 0.3491F));

        PartDefinition blade2 = blade.addOrReplaceChild("blade2", CubeListBuilder.create(), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.3142F, 0.0F, 0.0F));

        PartDefinition cube_r5 = blade2.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(112, 170).addBox(-1.0F, -9.0F, -97.0F, 1.0F, 15.0F, 71.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 1.0F, 0.096F, 0.0F, 0.3491F));

        PartDefinition cube_r6 = blade2.addOrReplaceChild("cube_r6", CubeListBuilder.create().texOffs(1, 155).addBox(-1.0F, -5.0F, -97.0F, 1.0F, 15.0F, 71.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 1.0F, -0.096F, 0.0F, 0.3491F));

        PartDefinition extras = partdefinition.addOrReplaceChild("extras", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));

        PartDefinition extras1 = extras.addOrReplaceChild("extras1", CubeListBuilder.create(), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, -0.3142F, 0.0F, 0.0F));

        PartDefinition cube_r7 = extras1.addOrReplaceChild("cube_r7", CubeListBuilder.create().texOffs(245, 134).addBox(-0.468F, -33.0F, -14.5F, 1.0F, 15.0F, 2.0F, new CubeDeformation(0.0F))
            .texOffs(245, 134).addBox(-0.5F, -49.0F, -64.0F, 1.0F, 47.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.5F, 21.5F, -17.0F, -0.3142F, 0.0F, 0.0F));

        PartDefinition extras2 = extras.addOrReplaceChild("extras2", CubeListBuilder.create(), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.3142F, 0.0F, 0.0F));

        PartDefinition cube_r8 = extras2.addOrReplaceChild("cube_r8", CubeListBuilder.create().texOffs(245, 134).addBox(-0.468F, -33.0F, -14.5F, 1.0F, 15.0F, 2.0F, new CubeDeformation(0.0F))
            .texOffs(245, 134).addBox(-0.5F, -49.0F, -64.0F, 1.0F, 47.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.5F, 21.5F, -17.0F, -0.3142F, 0.0F, 0.0F));

        return LayerDefinition.create(meshdefinition, 256, 256);
 }
}

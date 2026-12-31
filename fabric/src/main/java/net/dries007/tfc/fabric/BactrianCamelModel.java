/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
final class BactrianCamelModel extends EntityModel<CamelClient.State> {
    public static LayerDefinition createBodyLayer()
    {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        PartDefinition base = partdefinition.addOrReplaceChild("base", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));

        PartDefinition body = base.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 25).addBox(-8.0F, -12.0F, -23.5F, 15.0F, 12.0F, 27.0F, new CubeDeformation(0.0F)), PartPose.offset(0.5F, -20.0F, 9.5F));

        PartDefinition wool_body = body.addOrReplaceChild("wool_body", CubeListBuilder.create().texOffs(1, 89).addBox(-8.0F, -12.0F, -23.5F, 15.0F, 12.0F, 27.0F, new CubeDeformation(0.1F))
            .texOffs(20, -11).addBox(7.0F, 0.0F, -15.5F, 0.0F, 3.0F, 14.0F, new CubeDeformation(0.0F))
            .texOffs(16, -14).addBox(-8.0F, 0.0F, -15.5F, 0.0F, 3.0F, 14.0F, new CubeDeformation(0.0F))
            .texOffs(92, 52).addBox(-5.0F, -20.0F, -21.5F, 9.0F, 8.0F, 9.0F, new CubeDeformation(0.1F))
            .texOffs(72, 1).addBox(-5.0F, -20.0F, -7.5F, 9.0F, 8.0F, 9.0F, new CubeDeformation(0.1F)), PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition tail = body.addOrReplaceChild("tail", CubeListBuilder.create(), PartPose.offset(-0.5F, -9.0F, 3.5F));

        PartDefinition tail_r1 = tail.addOrReplaceChild("tail_r1", CubeListBuilder.create().texOffs(21, 34).addBox(-1.5F, 0.0F, 0.0F, 3.0F, 14.0F, 0.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 3.1416F, 0.0F));

        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(64, 92).addBox(-4.0F, -18.0F, -17.0F, 7.0F, 3.0F, 9.0F, new CubeDeformation(0.04F))
            .texOffs(58, 25).addBox(-4.0F, -4.0F, -15.0F, 7.0F, 8.0F, 19.0F, new CubeDeformation(0.01F))
            .texOffs(20, 7).addBox(-4.0F, -15.0F, -15.0F, 7.0F, 11.0F, 7.0F, new CubeDeformation(0.0F))
            .texOffs(58, 105).addBox(-3.0F, -15.0F, -21.0F, 5.0F, 5.0F, 6.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, -6.0F, -19.5F));

        PartDefinition wool_shey = head.addOrReplaceChild("wool_shey", CubeListBuilder.create().texOffs(0, 64).addBox(-4.0F, -10.0F, -17.0F, 7.0F, 6.0F, 9.0F, new CubeDeformation(0.02F))
            .texOffs(53, 64).addBox(-4.0F, -15.0F, -13.0F, 7.0F, 5.0F, 5.0F, new CubeDeformation(0.01F))
            .texOffs(82, 89).addBox(-4.0F, -4.0F, -16.0F, 7.0F, 8.0F, 16.0F, new CubeDeformation(0.1F))
            .texOffs(67, 64).addBox(-4.0F, -2.0F, -14.0F, 7.0F, 14.0F, 11.0F, new CubeDeformation(-0.3F))
            .texOffs(104, 70).addBox(-4.0F, -4.0F, -18.0F, 7.0F, 14.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition left_ear = head.addOrReplaceChild("left_ear", CubeListBuilder.create().texOffs(50, 19).addBox(0.0F, -0.5F, -1.0F, 3.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offset(2.5F, -14.0F, -9.5F));

        PartDefinition right_ear = head.addOrReplaceChild("right_ear", CubeListBuilder.create().texOffs(79, 20).addBox(-3.0F, -0.5F, -1.0F, 3.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offset(-3.5F, -14.0F, -9.5F));

        PartDefinition hump = body.addOrReplaceChild("hump", CubeListBuilder.create().texOffs(92, 113).addBox(-5.0F, -6.0F, -12.0F, 9.0F, 6.0F, 9.0F, new CubeDeformation(0.0F))
            .texOffs(23, 74).addBox(-5.0F, -6.0F, 2.0F, 9.0F, 6.0F, 9.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, -12.0F, -9.5F));

        PartDefinition right_front_leg = base.addOrReplaceChild("right_front_leg", CubeListBuilder.create().texOffs(0, 26).addBox(-2.5F, 2.0F, -2.5F, 5.0F, 21.0F, 5.0F, new CubeDeformation(0.0F))
            .texOffs(0, 82).addBox(-2.6F, 2.0F, -3.5F, 6.0F, 9.0F, 8.0F, new CubeDeformation(0.01F)), PartPose.offset(-4.9F, -23.0F, -10.5F));

        PartDefinition left_front_leg = base.addOrReplaceChild("left_front_leg", CubeListBuilder.create().texOffs(0, 0).addBox(-2.5F, 2.0F, -2.5F, 5.0F, 21.0F, 5.0F, new CubeDeformation(0.0F))
            .texOffs(0, 99).addBox(-3.4F, 2.0F, -3.5F, 6.0F, 9.0F, 8.0F, new CubeDeformation(0.01F)), PartPose.offset(4.9F, -23.0F, -10.5F));

        PartDefinition left_hind_leg = base.addOrReplaceChild("left_hind_leg", CubeListBuilder.create().texOffs(104, 26).addBox(-3.4F, 2.0F, -3.5F, 6.0F, 12.0F, 6.0F, new CubeDeformation(0.01F))
            .texOffs(57, 18).addBox(-2.5F, 2.0F, -2.5F, 5.0F, 21.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offset(4.9F, -23.0F, 9.5F));

        PartDefinition right_hind_leg = base.addOrReplaceChild("right_hind_leg", CubeListBuilder.create().texOffs(48, 0).addBox(-2.6F, 2.0F, -3.5F, 6.0F, 12.0F, 6.0F, new CubeDeformation(0.01F))
            .texOffs(108, 0).addBox(-2.5F, 2.0F, -2.5F, 5.0F, 21.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offset(-4.9F, -23.0F, 9.5F));

        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    private final ModelPart head,woolBody,woolHead;
    private final KeyframeAnimation walk,sit,sitPose,stand,idle,dash;
    BactrianCamelModel(ModelPart root){super(root);var body=root.getChild("base").getChild("body");head=body.getChild("head");woolBody=body.getChild("wool_body");woolHead=head.getChild("wool_shey");walk=BactrianCamelAnimation.CAMEL_WALK.bake(root);sit=BactrianCamelAnimation.CAMEL_SIT.bake(root);sitPose=BactrianCamelAnimation.CAMEL_SIT_POSE.bake(root);stand=BactrianCamelAnimation.CAMEL_STANDUP.bake(root);idle=BactrianCamelAnimation.CAMEL_IDLE.bake(root);dash=BactrianCamelAnimation.CAMEL_DASH.bake(root);}
    @Override public void setupAnim(CamelClient.State state){super.setupAnim(state);head.yRot=Math.clamp(state.yRot,-30f,30f)*(float)(Math.PI/180);head.xRot=Math.clamp(state.xRot,-25f,45f)*(float)(Math.PI/180);woolBody.visible=state.wool;woolHead.visible=state.wool;walk.applyWalk(state.walkAnimationPos,state.walkAnimationSpeed,2f,2.5f);sit.apply(state.sitAnimationState,state.ageInTicks);sitPose.apply(state.sitPoseAnimationState,state.ageInTicks);stand.apply(state.sitUpAnimationState,state.ageInTicks);idle.apply(state.idleAnimationState,state.ageInTicks);dash.apply(state.dashAnimationState,state.ageInTicks);}
}

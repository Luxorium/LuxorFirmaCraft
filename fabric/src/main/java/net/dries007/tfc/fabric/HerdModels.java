/* Geometry adapted from TFC, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
final class HerdModels
{
    static LayerDefinition cow()
    {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition root = meshdefinition.getRoot();

        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -9.0F, -8.0F, 12.0F, 10.0F, 18.0F, new CubeDeformation(0.0F)), PartPose.offset(6.0F, 11.0F, 0.0F));

        PartDefinition leftFrontLeg = body.addOrReplaceChild("leftFrontLeg", CubeListBuilder.create().texOffs(0, 42).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(-2.0F, 1.0F, -6.0F));

        PartDefinition rightHindLeg = body.addOrReplaceChild("rightHindLeg", CubeListBuilder.create().texOffs(40, 40).addBox(-2.0F, 0.0F, -3.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(-10.0F, 1.0F, 8.0F));

        PartDefinition rightFrontLeg = body.addOrReplaceChild("rightFrontLeg", CubeListBuilder.create().texOffs(28, 28).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(-10.0F, 1.0F, -6.0F));

        PartDefinition leftHindLeg = body.addOrReplaceChild("leftHindLeg", CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, 0.0F, -3.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(-2.0F, 1.0F, 8.0F));

        PartDefinition udder = body.addOrReplaceChild("udder", CubeListBuilder.create().texOffs(42, 0).addBox(-2.0F, -11.0F, 4.05F, 4.0F, 2.0F, 6.0F, new CubeDeformation(0.0F)), PartPose.offset(-6.0F, 11.0F, 0.0F));

        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 28).addBox(-4.0F, -3.0F, -6.0F, 8.0F, 8.0F, 6.0F, new CubeDeformation(0.0F)), PartPose.offset(-6.0F, -8.0F, -8.0F));

        PartDefinition hornR = head.addOrReplaceChild("hornR", CubeListBuilder.create().texOffs(0, 0).addBox(-1.0F, -2.0F, -1.0F, 1.0F, 3.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offset(-4.0F, -2.0F, -2.0F));

        PartDefinition hornR2 = hornR.addOrReplaceChild("hornR2", CubeListBuilder.create().texOffs(42, 8).addBox(0.0F, -2.0F, -1.25F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-1.0F, -2.0F, 0.0F, 0.0F, 0.0F, 0.4363F));

        PartDefinition hornL = head.addOrReplaceChild("hornL", CubeListBuilder.create().texOffs(12, 0).addBox(0.0F, -2.0F, -1.0F, 1.0F, 3.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offset(4.0F, -2.0F, -2.0F));

        PartDefinition hornL2 = hornL.addOrReplaceChild("hornL2", CubeListBuilder.create().texOffs(42, 11).addBox(-1.0F, -2.0F, -1.25F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(1.0F, -2.0F, 0.0F, 0.0F, 0.0F, -0.4363F));

        return LayerDefinition.create(meshdefinition, 64, 64);
    }

    static LayerDefinition yak()
    {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        PartDefinition body = partdefinition.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 46).addBox(-5.0F, -26.0F, -6.0F, 10.0F, 19.0F, 20.0F, new CubeDeformation(0.0F))
            .texOffs(0, 0).addBox(-7.0F, -24.0F, -11.0F, 14.0F, 20.0F, 26.0F, new CubeDeformation(0.0F))
            .texOffs(60, 46).addBox(-6.0F, -25.0F, -14.0F, 12.0F, 17.0F, 10.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 23.0F, 0.0F));

        PartDefinition neck = body.addOrReplaceChild("neck", CubeListBuilder.create().texOffs(56, 0).addBox(-3.0F, -2.0F, -3.0F, 6.0F, 5.0F, 10.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, -20.0F, -15.0F));

        PartDefinition head = neck.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-3.0F, -3.0F, -4.0F, 7.0F, 7.0F, 6.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-0.5F, 1.0F, -2.0F, 0.8727F, 0.0F, 0.0F));

        PartDefinition hornL1 = head.addOrReplaceChild("hornL1", CubeListBuilder.create().texOffs(31, 85).addBox(-2.6F, 0.3521F, -1.9674F, 3.0F, 1.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-1.0F, -4.0F, 0.0F, 0.0F, 0.0F, -0.2618F));

        PartDefinition hornL2 = hornL1.addOrReplaceChild("hornL2", CubeListBuilder.create().texOffs(0, 85).addBox(-1.608F, -0.2903F, -0.5F, 3.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-3.092F, 1.2903F, -1.1233F, 0.0F, 0.0F, -0.5236F));

        PartDefinition hornLCube3_r1 = hornL2.addOrReplaceChild("hornLCube3_r1", CubeListBuilder.create().texOffs(10, 87).addBox(-2.75F, -0.75F, 0.75F, 3.0F, 1.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-0.7014F, 1.2758F, 0.1107F, 0.0F, -1.1781F, 0.9163F));

        PartDefinition hornR1 = head.addOrReplaceChild("hornR1", CubeListBuilder.create().texOffs(18, 85).addBox(-0.4F, 0.3521F, -1.9674F, 3.0F, 1.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(2.0F, -4.0F, 0.0F, 0.0F, 0.0F, 0.2618F));

        PartDefinition hornR2 = hornR1.addOrReplaceChild("hornR2", CubeListBuilder.create().texOffs(0, 88).addBox(-2.5934F, -1.0661F, -0.4874F, 3.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(3.7934F, 2.5661F, -1.0126F, 0.0F, 0.0F, 0.5236F));

        PartDefinition hornRCube3_r1 = hornR2.addOrReplaceChild("hornRCube3_r1", CubeListBuilder.create().texOffs(10, 85).addBox(-0.25F, -0.75F, 0.0F, 3.0F, 1.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 1.1781F, -0.9163F));

        PartDefinition snout = head.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 13).addBox(-2.0F, -4.4102F, -4.0209F, 5.0F, 4.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 4.3499F, -4.0589F, 0.3491F, 0.0F, 0.0F));

        PartDefinition beard = head.addOrReplaceChild("beard", CubeListBuilder.create().texOffs(41, -3).addBox(0.0F, -1.0442F, -5.8944F, 0.0F, 5.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 7.0442F, -0.6163F, -0.8727F, 0.0F, 0.0F));

        PartDefinition legFL = body.addOrReplaceChild("legFL", CubeListBuilder.create().texOffs(0, 46).addBox(-1.25F, -6.0F, -1.5F, 4.0F, 15.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(3.25F, -8.0F, -7.5F));

        PartDefinition legFR = body.addOrReplaceChild("legFR", CubeListBuilder.create().texOffs(40, 46).addBox(-2.5F, -6.0F, -1.5F, 4.0F, 15.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(-3.5F, -8.0F, -7.5F));

        PartDefinition legBL = body.addOrReplaceChild("legBL", CubeListBuilder.create().texOffs(60, 73).addBox(-1.5F, -3.0F, -1.5F, 4.0F, 13.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(3.5F, -9.0F, 9.5F));

        PartDefinition legBR = body.addOrReplaceChild("legBR", CubeListBuilder.create().texOffs(76, 73).addBox(-2.5F, -3.0F, -1.5F, 4.0F, 13.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(-3.5F, -9.0F, 9.5F));

        PartDefinition udder = body.addOrReplaceChild("udder", CubeListBuilder.create().texOffs(56, 18).addBox(1.0F, -7.5F, 4.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(-3.0F, 1.0F, 0.0F));

        return LayerDefinition.create(meshdefinition, 128, 128);
    }
    static LayerDefinition sheep()
    {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        PartDefinition body = partdefinition.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 29).addBox(-4.0F, -5.0F, -8.0F, 8.0F, 8.0F, 16.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 11.0F, 0.0F));

        PartDefinition woolBody = body.addOrReplaceChild("woolBody", CubeListBuilder.create().texOffs(0, 0).addBox(-5.5F, -7.0F, -9.0F, 11.0F, 11.0F, 18.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition leftFrontLeg = body.addOrReplaceChild("leftFrontLeg", CubeListBuilder.create().texOffs(78, 0).addBox(2.0F, 1.0F, -7.0F, 3.0F, 12.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition woolLeftFrontLeg = leftFrontLeg.addOrReplaceChild("woolLeftFrontLeg", CubeListBuilder.create().texOffs(0, 53).addBox(8.0F, 1.0F, -8.0F, 5.0F, 6.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offset(-7.0F, 0.0F, 0.0F));

        PartDefinition rightFrontLeg = body.addOrReplaceChild("rightFrontLeg", CubeListBuilder.create().texOffs(66, 0).addBox(2.0F, 1.0F, -7.0F, 3.0F, 12.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offset(-7.0F, 0.0F, 0.0F));

        PartDefinition woolRightFrontLeg = rightFrontLeg.addOrReplaceChild("woolRightFrontLeg", CubeListBuilder.create().texOffs(53, 24).addBox(1.0F, 1.0F, -8.0F, 5.0F, 6.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition leftHindLeg = body.addOrReplaceChild("leftHindLeg", CubeListBuilder.create().texOffs(0, 29).addBox(2.0F, 1.0F, -7.0F, 3.0F, 12.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 12.25F));

        PartDefinition woolLeftHindLeg = leftHindLeg.addOrReplaceChild("woolLeftHindLeg", CubeListBuilder.create().texOffs(20, 53).addBox(8.0F, 1.0F, 4.25F, 5.0F, 6.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offset(-7.0F, 0.0F, -12.25F));

        PartDefinition rightHindLeg = body.addOrReplaceChild("rightHindLeg", CubeListBuilder.create().texOffs(0, 0).addBox(2.0F, 1.0F, -7.0F, 3.0F, 12.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offset(-7.0F, 0.0F, 12.25F));

        PartDefinition woolRightHindLeg = rightHindLeg.addOrReplaceChild("woolRightHindLeg", CubeListBuilder.create().texOffs(43, 48).addBox(1.0F, 1.0F, 4.25F, 5.0F, 6.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, -12.25F));

        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(40, 0).addBox(-3.0F, -6.0F, -5.0F, 6.0F, 6.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, -3.0F, -9.0F));

        PartDefinition woolHead = head.addOrReplaceChild("woolHead", CubeListBuilder.create().texOffs(32, 29).addBox(-3.5F, -6.5F, -3.75F, 7.0F, 7.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition leftHorn = head.addOrReplaceChild("leftHorn", CubeListBuilder.create().texOffs(90, 0).addBox(-1.0F, -2.0F, -1.0F, 3.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(2.5F, -5.0F, 0.0F, 0.0F, 0.0F, -0.6981F));

        PartDefinition cube_r1 = leftHorn.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(90, 8).addBox(-1.5039F, -1.0643F, -4.0F, 2.0F, 1.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(2.0F, 3.0F, 0.0F, 0.0F, 0.0F, -0.3491F));

        PartDefinition cube_r2 = leftHorn.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(90, 4).addBox(1.5F, 0.5F, -3.0F, 2.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0873F));

        PartDefinition cube_r3 = leftHorn.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(90, 10).addBox(0.75F, -0.75F, -2.0F, 2.0F, 3.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -0.48F));

        PartDefinition rightHorn = head.addOrReplaceChild("rightHorn", CubeListBuilder.create().texOffs(90, 0).mirror().addBox(-2.0F, -2.0F, -1.0F, 3.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)).mirror(false), PartPose.offsetAndRotation(-2.5F, -5.0F, 0.0F, 0.0F, 0.0F, 0.6981F));

        PartDefinition cube_r4 = rightHorn.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(90, 8).mirror().addBox(-0.4961F, -1.0643F, -4.0F, 2.0F, 1.0F, 1.0F, new CubeDeformation(0.0F)).mirror(false), PartPose.offsetAndRotation(-2.0F, 3.0F, 0.0F, 0.0F, 0.0F, 0.3491F));

        PartDefinition cube_r5 = rightHorn.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(90, 4).mirror().addBox(-3.5F, 0.5F, -3.0F, 2.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)).mirror(false), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -0.0873F));

        PartDefinition cube_r6 = rightHorn.addOrReplaceChild("cube_r6", CubeListBuilder.create().texOffs(90, 10).mirror().addBox(-2.75F, -0.75F, -2.0F, 2.0F, 3.0F, 2.0F, new CubeDeformation(0.0F)).mirror(false), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.48F));

        return LayerDefinition.create(meshdefinition, 128, 64);
    }

    static LayerDefinition alpaca()
    {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 31).addBox(-4.0F, -18.0F, -9.0F, 8.0F, 9.0F, 17.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 25.0F, 0.0F));
        PartDefinition wool_body_f = body.addOrReplaceChild("wool_body_f", CubeListBuilder.create().texOffs(0, 0).addBox(-4.5F, -19.0F, -10.0F, 9.0F, 12.0F, 19.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 0.0F));
        PartDefinition neck = body.addOrReplaceChild("neck", CubeListBuilder.create().texOffs(52, 42).addBox(-1.5F, -12.3983F, -4.1846F, 3.0F, 12.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, -15.0F, -6.0F, 0.0436F, 0.0F, 0.0F));
        PartDefinition head = neck.addOrReplaceChild("head", CubeListBuilder.create().texOffs(48, 9).addBox(-2.0872F, -4.5038F, -1.75F, 4.0F, 5.0F, 5.0F, new CubeDeformation(0.0F))
            .texOffs(56, 19).addBox(-1.0872F, -2.5038F, -3.75F, 2.0F, 3.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0872F, -12.4962F, -4.0F, -0.0436F, 0.0F, 0.0F));
        PartDefinition earL = head.addOrReplaceChild("earL", CubeListBuilder.create().texOffs(45, 42).addBox(-1.0F, -2.0F, 0.0F, 2.0F, 3.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(2.0F, -4.5F, 0.5F, 0.0873F, 0.0175F, 0.1396F));
        PartDefinition earR = head.addOrReplaceChild("earR", CubeListBuilder.create().texOffs(13, 0).addBox(-1.0F, -2.0F, 0.0F, 2.0F, 3.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-2.0F, -4.5F, 0.5F, 0.0873F, 0.0175F, -0.1396F));
        PartDefinition wool_head_f = head.addOrReplaceChild("wool_head_f", CubeListBuilder.create().texOffs(35, 31).addBox(-3.0F, -5.0F, -0.75F, 6.0F, 6.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 0.0F));
        PartDefinition wool_neck_f = neck.addOrReplaceChild("wool_neck_f", CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, -13.0F, -4.75F, 4.0F, 13.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 0.0F));
        PartDefinition tail = body.addOrReplaceChild("tail", CubeListBuilder.create().texOffs(35, 42).addBox(-1.0F, -1.0F, 0.0F, 2.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, -17.5F, 7.5F, 0.9599F, 0.0F, 0.0F));
        PartDefinition right_hind_leg = body.addOrReplaceChild("right_hind_leg", CubeListBuilder.create().texOffs(12, 57).addBox(-1.75F, -2.0F, -1.5F, 3.0F, 15.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offset(-3.0F, -14.0F, 6.5F));
        PartDefinition wool_right_hind_leg_f = right_hind_leg.addOrReplaceChild("wool_right_hind_leg_f", CubeListBuilder.create().texOffs(37, 0).addBox(-2.0F, -3.0F, -2.0F, 4.0F, 10.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 0.0F));
        PartDefinition left_hind_leg = body.addOrReplaceChild("left_hind_leg", CubeListBuilder.create().texOffs(0, 57).addBox(-1.25F, -2.0F, -1.5F, 3.0F, 15.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offset(3.0F, -14.0F, 6.5F));
        PartDefinition wool_left_hind_leg_f = left_hind_leg.addOrReplaceChild("wool_left_hind_leg_f", CubeListBuilder.create().texOffs(0, 31).addBox(4.0F, -3.0F, -2.0F, 4.0F, 10.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(-6.0F, 0.0F, 0.0F));
        PartDefinition right_front_leg = body.addOrReplaceChild("right_front_leg", CubeListBuilder.create().texOffs(12, 75).addBox(-1.5F, -1.0F, -1.5F, 3.0F, 11.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offset(-3.25F, -11.0F, -6.0F));
        PartDefinition wool_right_front_leg_f = right_front_leg.addOrReplaceChild("wool_right_front_leg_f", CubeListBuilder.create().texOffs(62, 54).addBox(-2.0F, -3.0F, -2.0F, 4.0F, 7.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 0.0F));
        PartDefinition left_front_leg = body.addOrReplaceChild("left_front_leg", CubeListBuilder.create().texOffs(0, 75).addBox(-1.25F, -1.0F, -1.5F, 3.0F, 11.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offset(3.0F, -11.0F, -6.0F));
        PartDefinition wool_left_front_leg_f = left_front_leg.addOrReplaceChild("wool_left_front_leg_f", CubeListBuilder.create().texOffs(59, 27).addBox(-2.0F, -3.0F, -2.0F, 4.0F, 7.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 0.0F));


        return LayerDefinition.create(mesh, 128, 128);
    }
    static LayerDefinition muskOx()
    {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        PartDefinition body = partdefinition.addOrReplaceChild("body", CubeListBuilder.create().texOffs(62, 21).addBox(-5.0F, -22.0F, -6.0F, 10.0F, 16.0F, 22.0F, new CubeDeformation(0.0F))
            .texOffs(56, 61).addBox(-6.0F, -19.0F, -11.0F, 12.0F, 16.0F, 24.0F, new CubeDeformation(0.0F))
            .texOffs(71, 102).addBox(-7.0F, -23.0F, -13.0F, 14.0F, 16.0F, 10.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 22.0F, 0.0F));

        PartDefinition neck = body.addOrReplaceChild("neck", CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, -2.0F, -3.0F, 4.0F, 5.0F, 9.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, -19.0F, -13.0F));

        PartDefinition head = neck.addOrReplaceChild("head", CubeListBuilder.create().texOffs(56, 0).addBox(-4.0F, -3.0F, -5.0F, 8.0F, 7.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 1.0F, -2.0F, 0.8727F, 0.0F, 0.0F));

        PartDefinition hornL1 = head.addOrReplaceChild("hornL1", CubeListBuilder.create().texOffs(13, 59).addBox(-2.6F, 0.3521F, -1.9674F, 3.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-2.5F, -4.0F, 0.0F, 0.0F, 0.0F, -0.2618F));

        PartDefinition hornL2 = hornL1.addOrReplaceChild("hornL2", CubeListBuilder.create().texOffs(0, 23).addBox(-1.608F, -0.2903F, -0.5F, 3.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-3.092F, 1.2903F, -1.1233F, 0.0F, 0.0F, -0.5236F));

        PartDefinition hornLCube3_r1 = hornL2.addOrReplaceChild("hornLCube3_r1", CubeListBuilder.create().texOffs(0, 0).addBox(-2.75F, -0.75F, 0.75F, 3.0F, 1.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-0.7014F, 1.2758F, 0.1107F, 0.0F, -1.1781F, 0.9163F));

        PartDefinition hornR1 = head.addOrReplaceChild("hornR1", CubeListBuilder.create().texOffs(14, 39).addBox(-0.4F, 0.3521F, -1.9674F, 3.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(2.5F, -4.0F, 0.0F, 0.0F, 0.0F, 0.2618F));

        PartDefinition hornR2 = hornR1.addOrReplaceChild("hornR2", CubeListBuilder.create().texOffs(10, 23).addBox(-2.5934F, -1.0661F, -0.4874F, 3.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(3.7934F, 2.5661F, -1.0126F, 0.0F, 0.0F, 0.5236F));

        PartDefinition hornRCube3_r1 = hornR2.addOrReplaceChild("hornRCube3_r1", CubeListBuilder.create().texOffs(17, 0).addBox(-0.25F, -0.75F, 0.0F, 3.0F, 1.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 1.1781F, -0.9163F));

        PartDefinition snout = head.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 117).addBox(-3.0F, -4.7102F, -3.799F, 6.0F, 5.0F, 6.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 4.3499F, -4.0589F, 0.3491F, 0.0F, 0.0F));

        PartDefinition beard = head.addOrReplaceChild("beard", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0442F, -5.8944F, 0.0F, 5.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 7.0442F, -0.6163F, -0.8727F, 0.0F, 0.0F));

        PartDefinition leftFrontLeg = body.addOrReplaceChild("leftFrontLeg", CubeListBuilder.create().texOffs(0, 38).addBox(-1.5F, -7.0F, -2.5F, 4.0F, 17.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(3.25F, -8.0F, -7.5F));

        PartDefinition rightFrontLeg = body.addOrReplaceChild("rightFrontLeg", CubeListBuilder.create().texOffs(86, 0).addBox(-2.25F, -7.0F, -2.5F, 4.0F, 17.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(-3.5F, -8.0F, -7.5F));

        PartDefinition leftHindLeg = body.addOrReplaceChild("leftHindLeg", CubeListBuilder.create().texOffs(102, 0).addBox(-1.75F, -2.0F, -1.5F, 4.0F, 13.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(3.5F, -9.0F, 9.5F));

        PartDefinition rightHindLeg = body.addOrReplaceChild("rightHindLeg", CubeListBuilder.create().texOffs(55, 103).addBox(-2.25F, -2.0F, -1.5F, 4.0F, 13.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(-3.5F, -9.0F, 9.5F));

        PartDefinition quiviut = body.addOrReplaceChild("quiviut", CubeListBuilder.create().texOffs(0, 88).addBox(-8.0F, -24.0F, -13.5F, 16.0F, 18.0F, 11.0F, new CubeDeformation(0.0F))
            .texOffs(0, 43).addBox(-6.5F, -22.5F, -10.5F, 13.0F, 15.0F, 27.0F, new CubeDeformation(0.0F))
            .texOffs(0, 0).addBox(-7.5F, -20.0F, -11.5F, 15.0F, 13.0F, 26.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 0.0F));

        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    static LayerDefinition goat() { return net.minecraft.client.model.animal.goat.GoatModel.createBodyLayer(); }
    static LayerDefinition pig()
    {
        CubeDeformation def = new CubeDeformation(0);
        MeshDefinition mesh = net.minecraft.client.model.QuadrupedModel.createBodyMesh(6, false, false, def);
        PartDefinition root = mesh.getRoot();
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0)
            .addBox(-4, -4, -8, 8, 8, 8, def).texOffs(16, 16).addBox(-2, 0, -9, 4, 3, 1, def), PartPose.offset(0, 12, -6));
        head.addOrReplaceChild("tusk1", CubeListBuilder.create().texOffs(32, 0).addBox(0, 0, 0, 1, 2, 1), PartPose.offsetAndRotation(-3, .5f, -9, (float)Math.PI / 12, 0, 0));
        head.addOrReplaceChild("tusk2", CubeListBuilder.create().texOffs(32, 0).addBox(0, 0, 0, 1, 2, 1), PartPose.offsetAndRotation(2, .5f, -9, (float)Math.PI / 12, 0, 0));
        return LayerDefinition.create(mesh, 64, 32);
    }

    static final class Model extends EntityModel<HerdClient.State>
    {
        private final String species;
        private final ModelPart body, head, neck, fl, fr, bl, br, udder, hornL, hornR;
        private final ModelPart[] wool;
        Model(ModelPart root, String species)
        {
            super(root); this.species = species; body = root.getChild("body");
            if (species.equals("goat") || species.equals("pig"))
            {
                head = root.getChild("head"); neck = udder = null;
                fl = root.getChild("left_front_leg"); fr = root.getChild("right_front_leg"); bl = root.getChild("left_hind_leg"); br = root.getChild("right_hind_leg");
                hornL = head.getChild(species.equals("goat") ? "left_horn" : "tusk1"); hornR = head.getChild(species.equals("goat") ? "right_horn" : "tusk2"); wool = new ModelPart[0];
            }
            else if (species.equals("cow"))
            {
                head = body.getChild("head"); neck = null; udder = body.getChild("udder");
                fl = body.getChild("leftFrontLeg"); fr = body.getChild("rightFrontLeg"); bl = body.getChild("leftHindLeg"); br = body.getChild("rightHindLeg");
                hornL = head.getChild("hornL").getChild("hornL2"); hornR = head.getChild("hornR").getChild("hornR2"); wool = new ModelPart[0];
            }
            else if (species.equals("yak"))
            {
                neck = body.getChild("neck"); head = neck.getChild("head"); udder = body.getChild("udder");
                fl = body.getChild("legFL"); fr = body.getChild("legFR"); bl = body.getChild("legBL"); br = body.getChild("legBR");
                hornL = head.getChild("hornL1"); hornR = head.getChild("hornR1"); wool = new ModelPart[0];
            }
            else if (species.equals("musk_ox"))
            {
                neck = body.getChild("neck"); head = neck.getChild("head"); udder = null;
                fl = body.getChild("leftFrontLeg"); fr = body.getChild("rightFrontLeg"); bl = body.getChild("leftHindLeg"); br = body.getChild("rightHindLeg");
                hornL = head.getChild("hornL1"); hornR = head.getChild("hornR1"); wool = new ModelPart[]{body.getChild("quiviut")};
            }
            else if (species.equals("sheep"))
            {
                head = body.getChild("head"); neck = udder = null;
                fl = body.getChild("leftFrontLeg"); fr = body.getChild("rightFrontLeg"); bl = body.getChild("leftHindLeg"); br = body.getChild("rightHindLeg");
                hornL = head.getChild("leftHorn"); hornR = head.getChild("rightHorn");
                wool = new ModelPart[]{body.getChild("woolBody"), head.getChild("woolHead"), fl.getChild("woolLeftFrontLeg"), fr.getChild("woolRightFrontLeg"), bl.getChild("woolLeftHindLeg"), br.getChild("woolRightHindLeg")};
            }
            else
            {
                neck = body.getChild("neck"); head = neck.getChild("head"); udder = hornL = hornR = null;
                fl = body.getChild("left_front_leg"); fr = body.getChild("right_front_leg"); bl = body.getChild("left_hind_leg"); br = body.getChild("right_hind_leg");
                wool = new ModelPart[]{body.getChild("wool_body_f")};
            }
        }
        @Override public void setupAnim(HerdClient.State state)
        {
            super.setupAnim(state);
            if (udder != null) udder.visible = !state.male && !state.isBaby;
            if (hornL != null) hornL.visible = hornR.visible = (species.equals("yak") || species.equals("goat")) ? !state.isBaby : state.male && !state.isBaby;
            if (species.equals("goat")) hornL.y = hornR.y = !state.male && !state.isBaby ? 2 : 0;
            for (ModelPart part : wool) part.visible = state.wool;
            if (neck == null) { head.xRot = state.xRot * ((float)Math.PI / 180f); head.yRot = state.yRot * ((float)Math.PI / (species.equals("goat") ? 540f : 180f)); }
            else
            {
                head.xRot = state.xRot * ((float)Math.PI / ((species.equals("yak") || species.equals("musk_ox")) ? 480f : 240f)) + ((species.equals("yak") || species.equals("musk_ox")) ? .873f : 0);
                neck.xRot = state.xRot * ((float)Math.PI / 720f);
                head.yRot = neck.yRot = state.yRot * ((float)Math.PI / 360f);
            }
            float phase = state.walkAnimationPos * (species.equals("sheep") ? .9f : .6662f), amount = (species.equals("sheep") ? .4f : 1.4f) * state.walkAnimationSpeed;
            br.xRot = fl.xRot = Mth.cos(phase) * amount;
            bl.xRot = fr.xRot = Mth.cos(phase + (float)Math.PI) * amount;
        }
    }
}

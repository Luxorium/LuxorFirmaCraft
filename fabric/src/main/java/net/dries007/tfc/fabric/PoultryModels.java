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

final class PoultryModels
{
    static LayerDefinition chicken()
    {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        PartDefinition body = partdefinition.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-3.0F, -6.0F, -6.0F, 6.0F, 6.0F, 8.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 21.0F, 0.0F));

        PartDefinition legR = body.addOrReplaceChild("legR", CubeListBuilder.create().texOffs(6, 0).addBox(-1.0F, 0.0F, 0.0F, 1.0F, 3.0F, 0.0F, new CubeDeformation(0.0F))
            .texOffs(17, 4).addBox(-2.0F, 3.0F, -3.0F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offset(-1.0F, 0.0F, 0.0F));

        PartDefinition legL = body.addOrReplaceChild("legL", CubeListBuilder.create().texOffs(0, 14).addBox(0.0F, 0.0F, 0.0F, 1.0F, 3.0F, 0.0F, new CubeDeformation(0.0F))
            .texOffs(23, 4).addBox(-1.0F, 3.0F, -3.0F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offset(1.0F, 0.0F, 0.0F));

        PartDefinition wingR = body.addOrReplaceChild("wingR", CubeListBuilder.create().texOffs(0, 23).addBox(-1.0F, 0.0F, -3.0F, 1.0F, 6.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(-3.0F, -6.0F, -2.0F));

        PartDefinition neck = body.addOrReplaceChild("neck", CubeListBuilder.create(), PartPose.offset(0.0F, -5.0F, -5.0F));

        PartDefinition head = neck.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 14).addBox(-1.5F, -5.9924F, -2.1743F, 4.0F, 6.0F, 3.0F, new CubeDeformation(0.0F))
            .texOffs(20, 0).addBox(-1.5F, -3.9924F, -4.1743F, 4.0F, 2.0F, 2.0F, new CubeDeformation(0.0F))
            .texOffs(0, 0).addBox(0.5F, -9.0F, -2.0F, 0.0F, 4.0F, 4.0F, new CubeDeformation(0.0F))
            .texOffs(0, 0).addBox(-0.5F, -2.0F, -3.25F, 2.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-0.5F, 0.5F, 0.5F, 0.0F, 0.0F, 0.0F));

        PartDefinition wingL = body.addOrReplaceChild("wingL", CubeListBuilder.create().texOffs(10, 23).addBox(0.0F, 0.0F, -3.0F, 1.0F, 6.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(3.0F, -6.0F, -2.0F));

        PartDefinition tail = body.addOrReplaceChild("tail", CubeListBuilder.create().texOffs(20, 13).addBox(0.0F, -11.0F, 0.0F, 0.0F, 12.0F, 8.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, -5.0F, 1.25F));

        PartDefinition left_r1 = tail.addOrReplaceChild("left_r1", CubeListBuilder.create().texOffs(33, 16).addBox(-0.5F, -9.0F, 0.0F, 0.0F, 10.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(1.0F, 0.0F, 0.0F, 0.0F, 0.0873F, 0.0F));

        PartDefinition right_r1 = tail.addOrReplaceChild("right_r1", CubeListBuilder.create().texOffs(33, 3).addBox(0.5F, -9.0F, 0.0F, 0.0F, 10.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-1.0F, 0.0F, 0.0F, 0.0F, -0.0873F, 0.0F));

        return LayerDefinition.create(meshdefinition, 64, 64);
    }


    static LayerDefinition duck()
    {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        PartDefinition body = partdefinition.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-3.0F, -9.0F, -5.0F, 6.0F, 6.0F, 9.0F, new CubeDeformation(0.0F))
            .texOffs(9, 15).addBox(-2.0F, -9.0F, 4.0F, 4.0F, 5.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 24.0F, 0.0F));

        PartDefinition legR = body.addOrReplaceChild("legR", CubeListBuilder.create().texOffs(0, 0).addBox(-1.0F, 0.0F, 0.0F, 1.0F, 3.0F, 0.0F, new CubeDeformation(0.0F))
            .texOffs(0, 0).addBox(-2.0F, 3.0F, -3.0F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offset(-1.0F, -3.0F, 0.0F));

        PartDefinition legL = body.addOrReplaceChild("legL", CubeListBuilder.create().texOffs(0, 3).addBox(0.0F, 0.0F, 0.0F, 1.0F, 3.0F, 0.0F, new CubeDeformation(0.0F))
            .texOffs(0, 3).addBox(-1.0F, 3.0F, -3.0F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offset(1.0F, -3.0F, 0.0F));

        PartDefinition wingR = body.addOrReplaceChild("wingR", CubeListBuilder.create().texOffs(0, 15).addBox(-1.0F, 0.0F, -2.0F, 1.0F, 5.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offset(-3.0F, -9.0F, -2.0F));

        PartDefinition neck = body.addOrReplaceChild("neck", CubeListBuilder.create().texOffs(0, 27).addBox(-1.0F, -5.0F, -2.0F, 3.0F, 6.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-0.5F, -7.0F, -4.0F, 0.0873F, 0.0F, 0.0F));

        PartDefinition head = neck.addOrReplaceChild("head", CubeListBuilder.create().texOffs(21, 0).addBox(-1.5F, -4.0F, -2.0F, 4.0F, 4.0F, 4.0F, new CubeDeformation(0.0F))
            .texOffs(25, 15).addBox(-1.0F, -2.0F, -5.0F, 3.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, -4.75F, -1.0F, -0.0873F, 0.0F, 0.0F));

        PartDefinition wingL = body.addOrReplaceChild("wingL", CubeListBuilder.create().texOffs(16, 15).addBox(0.0F, 0.0F, -2.0F, 1.0F, 5.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offset(3.0F, -9.0F, -2.0F));

        return LayerDefinition.create(meshdefinition, 64, 64);
    }


    static LayerDefinition quail()
    {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        PartDefinition body = partdefinition.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 12).addBox(-3.0F, -6.0F, -4.0F, 6.0F, 6.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 21.0F, -1.0F, -0.0873F, 0.0F, 0.0F));

        PartDefinition legR = body.addOrReplaceChild("legR", CubeListBuilder.create().texOffs(14, 0).addBox(-1.0F, 1.0F, 0.0F, 1.0F, 2.0F, 0.0F, new CubeDeformation(0.0F))
            .texOffs(23, 0).addBox(-2.0F, 3.0F, -2.0F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F))
            .texOffs(0, 12).addBox(-1.0F, -1.0F, -0.5F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-1.0F, 0.0F, 0.0F, 0.0873F, 0.0F, 0.0F));

        PartDefinition legL = body.addOrReplaceChild("legL", CubeListBuilder.create().texOffs(0, 15).addBox(0.0F, -1.0F, -0.5F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F))
            .texOffs(16, 0).addBox(0.0F, 1.0F, 0.0F, 1.0F, 2.0F, 0.0F, new CubeDeformation(0.0F))
            .texOffs(23, 4).addBox(-1.0F, 3.0F, -2.0F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(1.0F, 0.0F, 0.0F, 0.0873F, 0.0F, 0.0F));

        PartDefinition wingR = body.addOrReplaceChild("wingR", CubeListBuilder.create(), PartPose.offset(-3.0F, -5.0F, -1.0F));

        PartDefinition main_r1 = wingR.addOrReplaceChild("main_r1", CubeListBuilder.create().texOffs(26, 22).addBox(-1.0F, -1.0F, 0.0F, 1.0F, 4.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 1.0F, -2.0F, -0.0873F, 0.0F, 0.0F));

        PartDefinition neck = body.addOrReplaceChild("neck", CubeListBuilder.create(), PartPose.offsetAndRotation(0.0F, -4.0F, -2.5F, 0.0873F, 0.0F, 0.0F));

        PartDefinition cube_r1 = neck.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(0, 4).addBox(-2.5028F, -3.7661F, -1.1073F, 5.0F, 4.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 1.9166F, -0.909F, 0.6981F, 0.0044F, 0.0028F));

        PartDefinition head = neck.addOrReplaceChild("head", CubeListBuilder.create().texOffs(19, 11).addBox(-1.5F, -4.0436F, -1.001F, 4.0F, 5.0F, 3.0F, new CubeDeformation(0.0F))
            .texOffs(0, -3).addBox(0.5F, -7.0436F, -2.001F, 0.0F, 3.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-0.5F, -1.3334F, -2.909F, -0.0436F, 0.0F, 0.0F));

        PartDefinition beak_r1 = head.addOrReplaceChild("beak_r1", CubeListBuilder.create().texOffs(6, 0).addBox(-0.5F, 0.75F, -1.75F, 2.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, -3.0436F, -1.001F, 0.1745F, 0.0F, 0.0F));

        PartDefinition wingL = body.addOrReplaceChild("wingL", CubeListBuilder.create(), PartPose.offset(3.0F, -6.0F, -1.0F));

        PartDefinition main_r2 = wingL.addOrReplaceChild("main_r2", CubeListBuilder.create().texOffs(14, 25).addBox(0.0F, -1.0F, 0.0F, 1.0F, 4.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 2.0F, -2.0F, -0.0873F, 0.0F, 0.0F));

        PartDefinition tail = body.addOrReplaceChild("tail", CubeListBuilder.create().texOffs(0, 25).addBox(-2.0F, -2.0F, -1.25F, 4.0F, 4.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, -3.25F, 3.25F, 0.1309F, 0.0F, 0.0F));

        PartDefinition end_r1 = tail.addOrReplaceChild("end_r1", CubeListBuilder.create().texOffs(14, 2).addBox(-1.0F, -1.5F, -0.25F, 2.0F, 2.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, 0.0F, 2.0F, 0.1745F, 0.0F, 0.0F));

        return LayerDefinition.create(meshdefinition, 64, 64);
    }


    static final class Model extends EntityModel<PoultryClient.State>
    {
        private final String species;
        private final ModelPart body, neck, head, legL, legR, wingL, wingR;
        Model(ModelPart root, String species)
        {
            super(root); this.species = species; body = root.getChild("body"); neck = body.getChild("neck"); head = neck.getChild("head");
            legL = body.getChild("legL"); legR = body.getChild("legR"); wingL = body.getChild("wingL"); wingR = body.getChild("wingR");
        }
        @Override public void setupAnim(PoultryClient.State state)
        {
            super.setupAnim(state);
            float walk = state.walkAnimationPos, amount = state.walkAnimationSpeed;
            if (species.equals("chicken"))
            {
                float pose = state.male && !state.isBaby ? -.71f : 0;
                head.xRot = state.xRot * ((float)Math.PI / 180f); head.yRot = state.yRot * ((float)Math.PI / 180f);
                legR.xRot = Mth.cos(walk * .6662f) * 1.4f * amount - pose;
                legL.xRot = Mth.cos(walk * .6662f + (float)Math.PI) * 1.4f * amount - pose;
                body.xRot = pose; neck.xRot = -pose;
                if (!state.isInWater)
                {
                    body.xRot += Mth.cos(walk * .6662f + (float)Math.PI / 2f) * .25f * amount;
                    neck.xRot -= Mth.cos(walk * .6662f + (float)Math.PI / 2f) * .23f * amount;
                }
            }
            else
            {
                head.xRot = state.xRot * ((float)Math.PI / 240f); neck.xRot = state.xRot * ((float)Math.PI / 720f);
                head.yRot = neck.yRot = state.yRot * ((float)Math.PI / 360f);
                legR.xRot = Mth.cos(walk * .6662f) * 1.4f * amount;
                legL.xRot = Mth.cos(walk * .6662f + (float)Math.PI) * 1.4f * amount;
                if (!state.isInWater)
                {
                    body.zRot = Mth.cos(walk * .6662f + (float)Math.PI / 2f) * .3f * amount;
                    neck.zRot = Mth.cos(walk * .6662f + (float)Math.PI / 2f) * -.25f * amount;
                }
            }
            if (!state.onGround) { wingR.zRot = state.flap; wingL.zRot = -state.flap; }
        }
    }
}

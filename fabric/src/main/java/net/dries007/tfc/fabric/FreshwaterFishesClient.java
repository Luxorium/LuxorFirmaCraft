/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.animal.fish.CodModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

final class FreshwaterFishesClient
{
    static void register()
    {
        for (String name : FreshwaterFishes.NAMES)
        {
            if(name.equals("salmon"))
                Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,Identifier.fromNamespaceAndPath("tfc",name),
                    (EntityRendererProvider<net.minecraft.world.entity.animal.fish.Salmon>) net.minecraft.client.renderer.entity.SalmonRenderer::new);
            else
                Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,Identifier.fromNamespaceAndPath("tfc",name),
                    (EntityRendererProvider<FreshwaterFishes.Fish>) context -> new Renderer(context,name));
        }
        AquaticExtrasClient.register();
    }

    private static final class Renderer extends MobRenderer<FreshwaterFishes.Fish, LivingEntityRenderState, EntityModel<LivingEntityRenderState>>
    {
        private final Identifier texture;

        Renderer(EntityRendererProvider.Context context, String name)
        {
            super(context, model(context,name), 0.3f);
            texture = Identifier.fromNamespaceAndPath("tfc", "textures/entity/animal/" + name + ".png");
        }

        private static EntityModel<LivingEntityRenderState> model(EntityRendererProvider.Context ctx,String name)
        {
            return switch(name) {
                case "bluegill" -> new BluegillModel(BluegillModel.createBodyLayer().bakeRoot());
                case "northern_pike" -> new FishModelNorthernPike(FishModelNorthernPike.createBodyLayer().bakeRoot());
                case "burbot" -> new FishModelBurbot(FishModelBurbot.createBodyLayer().bakeRoot());
                case "arctic_char" -> new FishModelArcticChar(FishModelArcticChar.createBodyLayer().bakeRoot());
                case "muksun" -> new FishModelMuksun(FishModelMuksun.createBodyLayer().bakeRoot());
                case "tilapia" -> new FishModelTilapia(FishModelTilapia.createBodyLayer().bakeRoot());
                case "spotted_gudgeon" -> new FishModelSpottedGudgeon(FishModelSpottedGudgeon.createBodyLayer().bakeRoot());
                case "peacock_bass" -> new FishModelPeacockBass(FishModelPeacockBass.createBodyLayer().bakeRoot());
                case "pacu" -> new FishModelPacu(FishModelPacu.createBodyLayer().bakeRoot());
                case "red_piranha" -> new FishModelRedPiranha(FishModelRedPiranha.createBodyLayer().bakeRoot());
                default -> new CodModel(ctx.bakeLayer(ModelLayers.COD));
            };
        }

        @Override
        public LivingEntityRenderState createRenderState() { return new LivingEntityRenderState(); }

        @Override
        public Identifier getTextureLocation(LivingEntityRenderState state) { return texture; }

        @Override
        protected void setupRotations(LivingEntityRenderState state, PoseStack pose, float bodyRotation, float scale)
        {
            super.setupRotations(state, pose, bodyRotation, scale);
            pose.rotateDegrees(Axis.ZP, Mth.sin(0.6f * state.ageInTicks));
            if (!state.isInWater)
            {
                pose.translate(0.1f, 0.1f, -0.1f);
                pose.rotateDegrees(Axis.ZP, 90);
            }
        }
    }

    private static final class BluegillModel extends EntityModel<LivingEntityRenderState>
    {
        private final ModelPart backFins;

        BluegillModel(ModelPart root)
        {
            super(root);
            backFins = root.getChild("backFins");
        }

        static LayerDefinition createBodyLayer()
        {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            PartDefinition fins = root.addOrReplaceChild("backFins", CubeListBuilder.create().texOffs(4, 7)
                .addBox(-0.5f, -1.5f, 1, 1, 2, 2), PartPose.offset(0, 22, 0));
            fins.addOrReplaceChild("backFin2", CubeListBuilder.create().texOffs(8, 0)
                .addBox(0, -8.658f, 3.0603f, 0, 3, 1), PartPose.offsetAndRotation(0, 1, -5, -0.7854f, 0, 0));
            fins.addOrReplaceChild("backFin1", CubeListBuilder.create().texOffs(0, 9)
                .addBox(0, 1.342f, 3.0603f, 0, 3, 1), PartPose.offsetAndRotation(0, 1, -2, 0.7854f, 0, 0));
            root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-1, -1, -3, 2, 3, 4)
                .texOffs(0, 4).addBox(0, -2, -2, 0, 1, 3)
                .texOffs(0, 2).addBox(0, 2, 0, 0, 1, 1)
                .texOffs(2, 2).addBox(0, 2, -2, 0, 1, 1), PartPose.offset(0, 21, 0));
            root.addOrReplaceChild("front", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5f, -1.5f, -6, 1, 2, 1)
                .texOffs(0, 8).addBox(-0.5f, -1, -7, 1, 1, 1), PartPose.offset(0, 22, 2));
            return LayerDefinition.create(mesh, 16, 16);
        }

        @Override
        public void setupAnim(LivingEntityRenderState state)
        {
            super.setupAnim(state);
            backFins.yRot = -(state.isInWater ? 1 : 1.5f) * 0.45f * Mth.sin(0.6f * state.ageInTicks);
        }
    }
}

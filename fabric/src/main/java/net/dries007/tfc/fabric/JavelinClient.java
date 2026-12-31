/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;

final class JavelinClient extends EntityRenderer<ThrownJavelin,JavelinClient.State>
{
    static void register()
    {
        EntityRendererProvider<ThrownJavelin> provider=JavelinClient::new;
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("thrown_javelin"),provider);
    }
    static final class State extends EntityRenderState { float yaw,pitch; boolean foil; Identifier texture; }
    private final Model.Simple model;
    JavelinClient(EntityRendererProvider.Context context) { super(context); model=new Model.Simple(model().bakeRoot(),RenderTypes::entitySolid); }
    static LayerDefinition model()
    {
        var mesh=new MeshDefinition();var main=mesh.getRoot().addOrReplaceChild("bb_main",CubeListBuilder.create(),PartPose.offset(0,24,0));
        main.addOrReplaceChild("cube_r1",CubeListBuilder.create().texOffs(4,4).addBox(-.5f,-.5f,-4,1,1,1,new CubeDeformation(0)),PartPose.offsetAndRotation(0,-20,0,1.5708f,-.7854f,-3.1416f));
        main.addOrReplaceChild("cube_r2",CubeListBuilder.create().texOffs(0,4).addBox(.5f,-1,-1.5f,1,1,2,new CubeDeformation(0))
            .texOffs(0,0).addBox(0,-1.5f,.5f,2,2,2,new CubeDeformation(0)),PartPose.offsetAndRotation(-.5f,-23.5f,1,0,1.5708f,1.5708f));
        main.addOrReplaceChild("stick_r1",CubeListBuilder.create().texOffs(0,0).addBox(-.5f,-.5f,-16,1,1,32,new CubeDeformation(0)),PartPose.offsetAndRotation(0,-5,0,0,1.5708f,1.5708f));
        return LayerDefinition.create(mesh,128,128);
    }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(ThrownJavelin projectile,State state,float partial)
    {
        super.extractRenderState(projectile,state,partial);
        state.yaw=Mth.rotLerp(partial,projectile.yRotO,projectile.getYRot());
        state.pitch=Mth.lerp(partial,projectile.xRotO,projectile.getXRot()); state.foil=projectile.foil();
        Identifier id=BuiltInRegistries.ITEM.getKey(projectile.item().getItem()); String path=id.getPath();
        String material=path.equals("obsidian_javelin") ? "obsidian" : path.startsWith("metal/javelin/") ? path.substring("metal/javelin/".length()) : "stone";
        state.texture=LFC.id("textures/entity/projectiles/"+material+"_javelin.png");
    }
    @Override public void submit(State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera)
    {
        pose.pushPose();pose.rotateDegrees(Axis.YP,state.yaw-90);pose.rotateDegrees(Axis.ZP,state.pitch+90);
        collector.submitModel(model,Unit.INSTANCE,pose,state.foil ? RenderTypes.entitySolidGlint(state.texture) : RenderTypes.entitySolid(state.texture),state.lightCoords,OverlayTexture.NO_OVERLAY,state.outlineColor);
        pose.popPose();super.submit(state,pose,collector,camera);
    }
}

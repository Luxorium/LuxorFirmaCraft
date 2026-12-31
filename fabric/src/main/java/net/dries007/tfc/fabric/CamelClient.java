/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.CamelRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.CamelRenderState;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.animal.camel.Camel;
final class CamelClient extends MobRenderer<CamelPort,CamelClient.State,BactrianCamelModel> {
    private static final ModelLayerLocation LAYER=new ModelLayerLocation(LFC.id("bactrian_camel"),"main");
    static void register(){ModelLayerRegistry.registerModelLayer(LAYER,BactrianCamelModel::createBodyLayer);EntityRendererProvider<Camel> dromedary=CamelRenderer::new;EntityRendererProvider<CamelPort> bactrian=CamelClient::new;Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("dromedary_camel"),dromedary);Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("bactrian_camel"),bactrian);}
    private CamelClient(EntityRendererProvider.Context context){super(context,new BactrianCamelModel(context.bakeLayer(LAYER)),.6f);}
    static final class State extends CamelRenderState {boolean wool,old,saddled;}
    @Override public State createRenderState(){return new State();}
    @Override public Identifier getTextureLocation(State state){return LFC.id("textures/entity/animal/bactrian_camel_"+(state.old?(state.saddled?"old_saddle":"old"):(state.saddled?"saddle":"young"))+".png");}
    @Override public void extractRenderState(CamelPort camel,State state,float partial){super.extractRenderState(camel,state,partial);CamelRenderer.extractAdditionalState(camel,state,partial);state.wool=camel.hasWool();state.old=camel.isOld();state.saddled=camel.isSaddled();}
    @Override protected void scale(State state,PoseStack pose){if(state.isBaby){pose.scale(.45f,.45f,.45f);pose.translate(0,1.834375f,0);}super.scale(state,pose);}
}

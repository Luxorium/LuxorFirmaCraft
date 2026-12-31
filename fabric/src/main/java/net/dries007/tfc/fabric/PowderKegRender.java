/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.Registry;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
final class PowderKegRender implements BlockEntityRenderer<PowderKegData,PowderKegRender.State> {
    static void register(){BlockEntityRendererProvider<PowderKegData,State> provider=PowderKegRender::new;Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,LFC.id("powderkeg"),provider);}
    PowderKegRender(BlockEntityRendererProvider.Context context){}
    static final class State extends BlockEntityRenderState {float y,u0,u1,v0,v1;}
    public State createRenderState(){return new State();}
    @Override public void extractRenderState(PowderKegData data,State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(data,state,partial,camera,overlay);state.y=0;
        if(data.sealed())return;int count=0,max=0;for(ItemStack stack:data.items){count+=stack.getCount();max+=stack.isEmpty()?64:stack.getMaxStackSize();}if(count==0||max==0)return;
        state.y=(2f+12f*Math.min(1f,(float)count/max))/16f;
        var sprite=Minecraft.getInstance().getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_BLOCKS,LFC.id("block/powder/gunpowder")));
        state.u0=sprite.getU(0);state.u1=sprite.getU(1);state.v0=sprite.getV(0);state.v1=sprite.getV(1);
    }
    @Override public void submit(State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera){
        if(state.y==0)return;float y=state.y,u0=state.u0,u1=state.u1,v0=state.v0,v1=state.v1;int light=state.lightCoords;
        collector.submitCustomGeometry(pose,RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS),(matrix,out)->{
            vertex(out,matrix,.125f,y,.125f,u0,v0,light);vertex(out,matrix,.125f,y,.875f,u0,v1,light);vertex(out,matrix,.875f,y,.875f,u1,v1,light);vertex(out,matrix,.875f,y,.125f,u1,v0,light);
        });
    }
    private static void vertex(VertexConsumer out,PoseStack.Pose pose,float x,float y,float z,float u,float v,int light){out.addVertex(pose,x,y,z).setColor(0xffffffff).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,0,1,0);}
}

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
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.Registry;
import net.minecraft.world.phys.Vec3;

final class ScrapingRenderer implements BlockEntityRenderer<ScrapingBlock.Data,ScrapingRenderer.State> {
    private static final int[] DYE={0xf9fffe,0xf9801d,0xc74ebd,0x3ab3da,0xfed83d,0x80c71f,0xf38baa,0x474f52,0x9d9d97,0x169c9c,0x8932b8,0x3c44aa,0x835432,0x5e7c16,0xb02e26,0x1d1d21};
    static void register() { BlockEntityRendererProvider<ScrapingBlock.Data,State> provider=ScrapingRenderer::new; Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,LFC.id("scraping"),provider); }
    static final class State extends BlockEntityRenderState { int positions,color1,color2; boolean ready; float u0,u1,v0,v1,ou0,ou1,ov0,ov1; }
    ScrapingRenderer(BlockEntityRendererProvider.Context ctx) {}
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(ScrapingBlock.Data data,State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(data,state,partial,camera,overlay);
        state.ready=data.inputTexture!=null && data.outputTexture!=null;
        if (!state.ready) return;
        TextureAtlasSprite in=Minecraft.getInstance().getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_BLOCKS,blockSprite(data.inputTexture)));
        TextureAtlasSprite out=Minecraft.getInstance().getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_BLOCKS,blockSprite(data.outputTexture)));
        state.u0=in.getU0(); state.u1=in.getU1(); state.v0=in.getV0(); state.v1=in.getV1();
        state.ou0=out.getU0(); state.ou1=out.getU1(); state.ov0=out.getV0(); state.ov1=out.getV1();
        state.positions=data.positions & 0xffff; state.color1=color(data.color1); state.color2=color(data.color2);
    }
    private static net.minecraft.resources.Identifier blockSprite(net.minecraft.resources.Identifier id) {
        return id.getNamespace().equals("tfc") && id.getPath().startsWith("item/")
            ? net.minecraft.resources.Identifier.fromNamespaceAndPath("tfc", "block/scraping/" + id.getPath().substring(5)) : id;
    }
    private static int color(int id) { return id>=0 && id<DYE.length ? 0xff000000|DYE[id] : -1; }
    @Override public void submit(State s,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera) {
        if (!s.ready) return;
        collector.submitCustomGeometry(pose,RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS),(matrix,vertex)-> {
            for (int z=0;z<4;z++) for (int x=0;x<4;x++) {
                boolean scraped=(s.positions&(1<<(x+4*z)))!=0;
                float u0=scraped?s.ou0:s.u0,u1=scraped?s.ou1:s.u1,v0=scraped?s.ov0:s.v0,v1=scraped?s.ov1:s.v1;
                float a=x/4f,b=z/4f,c=(x+1)/4f,d=(z+1)/4f;
                float ua=u0+(u1-u0)*a,uc=u0+(u1-u0)*c,vb=v0+(v1-v0)*b,vd=v0+(v1-v0)*d;
                int color=scraped?s.color2:s.color1;
                vertex(vertex,matrix,a,b,ua,vb,color,s.lightCoords); vertex(vertex,matrix,a,d,ua,vd,color,s.lightCoords);
                vertex(vertex,matrix,c,d,uc,vd,color,s.lightCoords); vertex(vertex,matrix,c,b,uc,vb,color,s.lightCoords);
            }
        });
    }
    private static void vertex(VertexConsumer v,PoseStack.Pose pose,float x,float z,float u,float w,int color,int light) {
        v.addVertex(pose,x,.01f,z).setColor(color).setUv(u,w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,0,1,0);
    }
}

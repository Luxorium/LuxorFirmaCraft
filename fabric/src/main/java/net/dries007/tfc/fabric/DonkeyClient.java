/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.animal.equine.DonkeyModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.DonkeyRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HorseRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.DonkeyRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.animal.equine.Horse;

final class DonkeyClient {
    static void register(){
        EntityRendererProvider<DonkeyPort> donkey=c->new PackedRenderer(c,false);
        EntityRendererProvider<DonkeyPort> mule=c->new PackedRenderer(c,true);
        EntityRendererProvider<Horse> horse=HorseRenderer::new;
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("donkey"),donkey);
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("mule"),mule);
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("horse"),horse);CamelClient.register();
    }
    static final class PackState extends DonkeyRenderState {Identifier packTexture;final DonkeyRenderState pack=new DonkeyRenderState();}
    private static final class PackedRenderer extends DonkeyRenderer<DonkeyPort> {
        PackedRenderer(EntityRendererProvider.Context c,boolean mule){
            super(c,mule?EquipmentClientInfo.LayerType.MULE_SADDLE:EquipmentClientInfo.LayerType.DONKEY_SADDLE,mule?ModelLayers.MULE_SADDLE:ModelLayers.DONKEY_SADDLE,mule?Type.MULE:Type.DONKEY,mule?Type.MULE_BABY:Type.DONKEY_BABY);
            DonkeyModel adult=packModel(c,mule?ModelLayers.MULE:ModelLayers.DONKEY,false),baby=packModel(c,mule?ModelLayers.MULE_BABY:ModelLayers.DONKEY_BABY,true);
            addLayer(new RenderLayer<DonkeyRenderState,DonkeyModel>(this){
                @Override public void submit(PoseStack pose,SubmitNodeCollector collector,int light,DonkeyRenderState raw,float yRot,float xRot){
                    PackState state=(PackState)raw;if(state.packTexture==null)return;
                    collector.submitModel(state.isBaby?baby:adult,state.pack,pose,state.packTexture,light,OverlayTexture.NO_OVERLAY,state.outlineColor);
                }
            });
        }
        private static DonkeyModel packModel(EntityRendererProvider.Context context,ModelLayerLocation layer,boolean baby){
            var root=context.bakeLayer(layer);root.getAllParts().forEach(part->part.skipDraw=true);var body=root.getChild("body");body.getChild("left_chest").skipDraw=false;body.getChild("right_chest").skipDraw=false;return baby?new net.minecraft.client.model.animal.equine.BabyDonkeyModel(root):new DonkeyModel(root);
        }
        @Override public DonkeyRenderState createRenderState(){return new PackState();}
        @Override public void extractRenderState(DonkeyPort animal,DonkeyRenderState raw,float partial){
            super.extractRenderState(animal,raw,partial);PackState state=(PackState)raw;state.packTexture=null;var stack=animal.pack();if(stack.isEmpty())return;
            Identifier item=BuiltInRegistries.ITEM.getKey(stack.getItem());String name=item.getPath();String wood="oak",suffix="";
            if(item.getNamespace().equals("tfc")&&name.startsWith("wood/chest/"))wood=name.substring("wood/chest/".length());
            else if(item.getNamespace().equals("tfc")&&name.startsWith("wood/trapped_chest/"))wood=name.substring("wood/trapped_chest/".length());
            else if(item.getNamespace().equals("tfc")&&name.startsWith("wood/barrel/")){wood=name.substring("wood/barrel/".length());suffix="_barrel";}
            state.packTexture=LFC.id("textures/entity/chest/horse/"+wood+suffix+".png");state.hasChest=false;
            DonkeyRenderState p=state.pack;p.hasChest=true;p.isBaby=state.isBaby;p.ageInTicks=state.ageInTicks;p.xRot=state.xRot;p.yRot=state.yRot;p.walkAnimationPos=state.walkAnimationPos;p.walkAnimationSpeed=state.walkAnimationSpeed;p.eatAnimation=state.eatAnimation;p.standAnimation=state.standAnimation;p.feedingAnimation=state.feedingAnimation;p.isRidden=state.isRidden;p.animateTail=state.animateTail;
        }
    }
}

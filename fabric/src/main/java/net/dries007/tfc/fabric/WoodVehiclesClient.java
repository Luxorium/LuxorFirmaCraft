/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.boat.BoatModel;
import net.minecraft.client.model.object.boat.RaftModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.AbstractBoatRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MinecartRenderer;
import net.minecraft.client.renderer.entity.state.BoatRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;

/** Original wood hull textures and separately textured chest overlays. */
final class WoodVehiclesClient
{
    private static ModelLayerLocation layer(String path) { return new ModelLayerLocation(LFC.id(path),"main"); }
    static void register() {
        for(String wood:WoodVehicles.BOATS.keySet()) {
            var hull=layer("boat/"+wood); var chest=layer("chest_boat/"+wood); boolean raft=wood.equals("palm");
            ModelLayerRegistry.registerModelLayer(hull,()->raft ? RaftModel.createRaftModel() : BoatModel.createBoatModel());
            ModelLayerRegistry.registerModelLayer(chest,()->raft ? RaftModel.createChestRaftModel() : BoatModel.createChestBoatModel());
            // A renderer provider is itself a registry value. Every entity ID needs a distinct instance.
            final EntityRendererProvider<AbstractBoat> boat=context->new Renderer(context,wood,hull,chest,raft);
            Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("boat/"+wood),boat);
            Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("chest_boat/"+wood),(EntityRendererProvider<AbstractBoat>)boat::create);
        }
        final EntityRendererProvider<AbstractMinecart> minecart=CartRenderer::new;
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("chest_minecart"),minecart);
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("holding_minecart"),(EntityRendererProvider<AbstractMinecart>)minecart::create);
    }
    static final class CartState extends net.minecraft.client.renderer.entity.state.MinecartRenderState { String chestWood; boolean trapped; }
    /** Chests use animated block-entity models, which the vanilla minecart block-model path cannot render. */
    static final class CartRenderer extends MinecartRenderer {
        private final net.minecraft.client.model.object.chest.ChestModel chest;
        private final net.minecraft.client.resources.model.sprite.SpriteGetter sprites;
        private final net.minecraft.client.renderer.block.BlockModelResolver blocks;
        CartRenderer(EntityRendererProvider.Context context) {
            super(context,ModelLayers.CHEST_MINECART);
            chest=new net.minecraft.client.model.object.chest.ChestModel(context.bakeLayer(ModelLayers.CHEST));
            sprites=context.getSprites();blocks=context.getBlockModelResolver();
        }
        @Override public net.minecraft.client.renderer.entity.state.MinecartRenderState createRenderState(){return new CartState();}
        @Override public void extractRenderState(AbstractMinecart cart,net.minecraft.client.renderer.entity.state.MinecartRenderState original,float partial){
            super.extractRenderState(cart,original,partial);CartState state=(CartState)original;state.chestWood=null;
            var stack=cart instanceof WoodVehicles.CargoCart cargo?cargo.chestItem():cart instanceof WoodVehicles.HoldingCart holder?holder.held():net.minecraft.world.item.ItemStack.EMPTY;
            if(stack.getItem() instanceof net.minecraft.world.item.BlockItem block && block.getBlock() instanceof WoodChest wood){
                state.chestWood=wood.wood;state.trapped=wood.trapped;
                // The parent renderer only calls submitMinecartContents for a nonempty block model.
                // Supply a harmless model as a trigger; our override submits the actual chest instead.
                blocks.update(state.displayBlockModel,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(),BLOCK_DISPLAY_CONTEXT);
            }
        }
        @Override protected void submitMinecartContents(net.minecraft.client.renderer.entity.state.MinecartRenderState original,net.minecraft.client.renderer.block.BlockModelRenderState model,PoseStack pose,SubmitNodeCollector collector,int light){
            CartState state=(CartState)original;if(state.chestWood==null){super.submitMinecartContents(original,model,pose,collector,light);return;}
            var texture=net.minecraft.client.renderer.Sheets.CHEST_MAPPER.apply(LFC.id((state.trapped?"trapped/":"normal/")+state.chestWood));
            pose.pushPose();pose.mulPose(net.minecraft.client.renderer.blockentity.ChestRenderer.modelTransformation(net.minecraft.core.Direction.NORTH));
            collector.submitModel(chest,0f,pose,light,OverlayTexture.NO_OVERLAY,-1,texture,sprites,0);pose.popPose();
        }
    }
    private static final class State extends BoatRenderState { String chestWood; }
    private static final class Renderer extends AbstractBoatRenderer
    {
        private final EntityModel<BoatRenderState> hull,chest;
        private final Model.Simple waterMask;
        Renderer(EntityRendererProvider.Context context,String wood,ModelLayerLocation hullLayer,ModelLayerLocation chestLayer,boolean raft) {
            super(context,LFC.id("textures/entity/boat/"+wood+".png"));
            hull=raft?new RaftModel(context.bakeLayer(hullLayer)):new BoatModel(context.bakeLayer(hullLayer));
            chest=raft?new RaftModel(context.bakeLayer(chestLayer)):new BoatModel(context.bakeLayer(chestLayer));
            waterMask=raft ? null : new Model.Simple(context.bakeLayer(ModelLayers.BOAT_WATER_PATCH),ignored->RenderTypes.waterMask());
        }
        @Override protected EntityModel<BoatRenderState> model() {return hull;}
        @Override public BoatRenderState createRenderState() {return new State();}
        @Override public void extractRenderState(AbstractBoat boat,BoatRenderState state,float partial) {
            super.extractRenderState(boat,state,partial); State s=(State)state; s.chestWood=null;
            if(boat instanceof WoodVehicles.CargoBoat cargo) {
                String wood="oak"; var stack=cargo.chestItem(); var id=BuiltInRegistries.ITEM.getKey(stack.getItem());
                if(id.getNamespace().equals(LFC.MOD_ID)) {
                    String path=id.getPath(); if(path.startsWith("wood/chest/")) wood=path.substring("wood/chest/".length());
                    else if(path.startsWith("wood/trapped_chest/")) wood=path.substring("wood/trapped_chest/".length());
                    if(!WoodVehicles.BOATS.containsKey(wood)) wood="oak";
                }
                s.chestWood=wood;
            }
        }
        @Override protected void submitTypeAdditions(BoatRenderState state,PoseStack pose,SubmitNodeCollector collector,int light) {
            if(waterMask!=null && !state.isUnderWater) collector.submitModel(waterMask,Unit.INSTANCE,pose,texture,light,OverlayTexture.NO_OVERLAY,state.outlineColor);
            String wood=((State)state).chestWood;
            if(wood!=null) collector.submitModel(chest,state,pose,LFC.id("textures/entity/chest_boat/"+wood+".png"),light,OverlayTexture.NO_OVERLAY,state.outlineColor);
        }
    }
    private WoodVehiclesClient() {}
}

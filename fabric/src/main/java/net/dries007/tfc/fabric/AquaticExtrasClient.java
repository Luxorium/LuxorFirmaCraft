/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.CodRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.PufferfishRenderer;
import net.minecraft.client.renderer.entity.TropicalFishRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.animal.fish.Cod;
import net.minecraft.world.entity.animal.fish.Pufferfish;
import net.minecraft.world.entity.animal.fish.TropicalFish;

final class AquaticExtrasClient
{
    static void register()
    {
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("cod"),(EntityRendererProvider<Cod>)CodRenderer::new);
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("tropical_fish"),(EntityRendererProvider<TropicalFish>)TropicalFishRenderer::new);
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("pufferfish"),(EntityRendererProvider<Pufferfish>)PufferfishRenderer::new);
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("jellyfish"),(EntityRendererProvider<AquaticExtras.Jelly>)JellyRenderer::new);
        for(String name:AquaticExtras.CRITTERS)
            Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id(name),(EntityRendererProvider<AquaticExtras.Critter>)ctx->new CritterRenderer(ctx,name));
    }
    static final class State extends LivingEntityRenderState
    {
        final AnimationState idle=new AnimationState(),hurt=new AnimationState(),swimming=new AnimationState(),thrown=new AnimationState();
        boolean onGround; int variant;
    }
    private static final class JellyRenderer extends MobRenderer<AquaticExtras.Jelly,State,FishModelJellyfish>
    {
        JellyRenderer(EntityRendererProvider.Context ctx){super(ctx,new FishModelJellyfish(FishModelJellyfish.createBodyLayer().bakeRoot()),.3f);}
        @Override public State createRenderState(){return new State();}
        @Override public void extractRenderState(AquaticExtras.Jelly entity,State state,float partial)
        {super.extractRenderState(entity,state,partial);state.variant=entity.variant();state.idle.copyFrom(entity.idle);state.swimming.copyFrom(entity.swimming);state.thrown.copyFrom(entity.thrown);}
        @Override public Identifier getTextureLocation(State state){return LFC.id("textures/entity/animal/jellyfish_"+AquaticExtras.Jelly.COLORS[state.variant]+".png");}
    }
    private static final class CritterRenderer extends MobRenderer<AquaticExtras.Critter,State,EntityModel<? super State>>
    {
        private final Identifier texture;
        CritterRenderer(EntityRendererProvider.Context ctx,String name)
        {super(ctx,model(name),.3f);texture=LFC.id("textures/entity/animal/"+name+".png");}
        private static EntityModel<? super State> model(String name)
        {
            return switch(name){
                case "isopod" -> new FishModelIsopod(FishModelIsopod.createBodyLayer().bakeRoot());
                case "horseshoe_crab" -> new FishModelHorseshoeCrab(FishModelHorseshoeCrab.createBodyLayer().bakeRoot());
                default -> new FishModelLobster(FishModelLobster.createBodyLayer().bakeRoot());
            };
        }
        @Override public State createRenderState(){return new State();}
        @Override public void extractRenderState(AquaticExtras.Critter entity,State state,float partial)
        {super.extractRenderState(entity,state,partial);state.idle.copyFrom(entity.idle);state.hurt.copyFrom(entity.hurt);state.onGround=entity.onGround();}
        @Override public Identifier getTextureLocation(State state){return texture;}
    }
    private AquaticExtrasClient(){}
}

/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.animal.squid.SquidModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.SquidRenderer;
import net.minecraft.client.renderer.entity.GlowSquidRenderer;
import net.minecraft.client.renderer.entity.DolphinRenderer;
import net.minecraft.core.Registry;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.entity.animal.squid.GlowSquid;
import net.minecraft.world.entity.animal.dolphin.Dolphin;
final class MarineAnimalsClient
{
    static void register()
    {
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("penguin"),(EntityRendererProvider<MarinePenguin>)PenguinRenderer::new);
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("squid"),(EntityRendererProvider<Squid>)ctx->new SquidRenderer<>(ctx,new SquidModel(ctx.bakeLayer(ModelLayers.SQUID)),new SquidModel(ctx.bakeLayer(ModelLayers.SQUID_BABY))));
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("octopoteuthis"),(EntityRendererProvider<GlowSquid>)ctx->new GlowSquidRenderer(ctx,new SquidModel(ctx.bakeLayer(ModelLayers.GLOW_SQUID)),new SquidModel(ctx.bakeLayer(ModelLayers.GLOW_SQUID_BABY))));
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("dolphin"),(EntityRendererProvider<Dolphin>)DolphinRenderer::new);
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("orca"),(EntityRendererProvider<MarineAnimals.MarineDolphin>)OrcaRenderer::new);
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("manatee"),(EntityRendererProvider<MarineAnimals.Manatee>)ManateeRenderer::new);
    }
    static final class PenguinState extends LivingEntityRenderState {boolean water;}
    static final class PenguinRenderer extends MobRenderer<MarinePenguin,PenguinState,MarinePenguinModel>
    {
        PenguinRenderer(EntityRendererProvider.Context ctx){super(ctx,new MarinePenguinModel(MarinePenguinModel.createBodyLayer().bakeRoot()),.2f);}
        @Override public PenguinState createRenderState(){return new PenguinState();}
        @Override public void extractRenderState(MarinePenguin penguin,PenguinState state,float partial)
        {super.extractRenderState(penguin,state,partial);state.water=penguin.isInWater();}
        @Override protected void setupRotations(PenguinState state,PoseStack pose,float a,float b)
        {super.setupRotations(state,pose,a,b);if(state.water){pose.translate(0,.4,0);pose.rotateDegrees(Axis.XP,270);pose.translate(0,-.4,0);}}
        @Override protected void scale(PenguinState state,PoseStack pose){if(state.isBaby)pose.scale(.7f,.7f,.7f);super.scale(state,pose);}
        @Override public Identifier getTextureLocation(PenguinState state){return LFC.id("textures/entity/animal/penguin.png");}
    }
    static final class OrcaState extends LivingEntityRenderState
    {final AnimationState attack=new AnimationState();boolean aggressive;}
    static final class OrcaRenderer extends MobRenderer<MarineAnimals.MarineDolphin,OrcaState,MarineOrcaModel>
    {
        OrcaRenderer(EntityRendererProvider.Context ctx){super(ctx,new MarineOrcaModel(MarineOrcaModel.createBodyLayer().bakeRoot()),.3f);}
        @Override public OrcaState createRenderState(){return new OrcaState();}
        @Override public void extractRenderState(MarineAnimals.MarineDolphin mob,OrcaState state,float partial)
        {super.extractRenderState(mob,state,partial);state.attack.copyFrom(mob.attacking);state.aggressive=mob.isAggressive();}
        @Override public Identifier getTextureLocation(OrcaState state){return LFC.id("textures/entity/animal/orca.png");}
    }
    static final class State extends LivingEntityRenderState
    {final AnimationState swimming=new AnimationState(),idle=new AnimationState();boolean algae;}
    static final class ManateeRenderer extends MobRenderer<MarineAnimals.Manatee,State,MarineManateeModel>
    {
        ManateeRenderer(EntityRendererProvider.Context ctx){super(ctx,new MarineManateeModel(MarineManateeModel.createBodyLayer().bakeRoot()),.3f);}
        @Override public State createRenderState(){return new State();}
        @Override public void extractRenderState(MarineAnimals.Manatee mob,State state,float partial)
        {super.extractRenderState(mob,state,partial);state.swimming.copyFrom(mob.swimming);state.idle.copyFrom(mob.idle);state.algae=mob.hasAlgae();}
        @Override public Identifier getTextureLocation(State state){return LFC.id("textures/entity/animal/manatee"+(state.algae?"_algae":"")+".png");}
    }
    private MarineAnimalsClient(){}
}
